package io.github.namecallfilter.gpui.bench.macrobenchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.Metric
import androidx.benchmark.macro.TraceMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.traceprocessor.TraceProcessor

/** How many times each benchmark measures its journey. */
const val ITERATIONS = 10

/**
 * Each app compiled as Play installs it: with its baseline profile, which the benchmark fails without, and the rest
 * left to the JIT.
 */
val Compilation = CompilationMode.Partial(BaselineProfileMode.Require)

/**
 * What a journey of frames is measured by: how long each frame took and by how much it was late, the share of frames
 * that were late, how long the main thread's frames took on average, and how long each app's own work took in all. The
 * work is summed rather than averaged, as a journey may not do some of it at all: gpui-native's host drags a sheet
 * without a batch to apply.
 */
@OptIn(ExperimentalMetricApi::class)
fun frameMetrics(app: App): List<Metric> {
	val sections = listOf(TraceSectionMetric("Choreographer#doFrame%", TraceSectionMetric.Mode.Average, "doFrame")) +
		app.sections.map { TraceSectionMetric(it, TraceSectionMetric.Mode.Sum) }
	return listOf(FrameTimingMetric(), JankMetric()) + sections
}

/**
 * `inputToDrawMs`: for each input that the app's main thread took, from then to the end of the first frame that its
 * RenderThread drew after the app's views took what the input changed. An input after which the next came before the
 * views took the change is left out, as its change cannot be told from the next one's: so of a tap, mostly its up.
 */
@OptIn(ExperimentalMetricApi::class)
class InputToDrawMetric(private val app: App) : TraceMetric() {
	override fun getMeasurements(captureInfo: CaptureInfo, traceSession: TraceProcessor.Session): List<Measurement> {
		fun spans(where: String) = traceSession.query(
			"""
			select s.ts as start, s.ts + s.dur as finish, s.name as name
			from slice s join thread_track tt on s.track_id = tt.id join thread t using (utid) join process p using (upid)
			where p.name = '${captureInfo.targetPackageName}' and ($where) order by s.ts
			""",
		).map { Span(it.string("name"), it.long("start"), it.long("finish")) }.toList()
		val inputs = spans("t.tid = p.pid and s.name like 'deliverInputEvent%'")
		val applies = spans("s.name in (${app.applies.joinToString { "'$it'" }})")
		val draws = spans("s.name like 'DrawFrame%'")
		val latencies = inputs.mapIndexedNotNull { at, input ->
			val next = inputs.getOrNull(at + 1)?.start ?: Long.MAX_VALUE
			var taken = input.finish
			var after = input.start
			for (section in app.applies) {
				val span = applies.firstOrNull { it.name == section && it.start > after } ?: return@mapIndexedNotNull null
				after = span.start
				taken = span.finish
			}
			if (taken > next) return@mapIndexedNotNull null
			draws.firstOrNull { it.start >= taken }?.let { (it.finish - input.start) / 1e6 }
		}
		return if (latencies.isEmpty()) emptyList() else listOf(Measurement("inputToDrawMs", latencies))
	}

	private class Span(val name: String, val start: Long, val finish: Long)
}

/**
 * `jankPercent`: the share of the app's frames that SurfaceFlinger's frame timeline saw presented late, for whatever
 * reason. A device without the frame timeline, as before Android 12, reports none.
 */
@OptIn(ExperimentalMetricApi::class)
private class JankMetric : TraceMetric() {
	override fun getMeasurements(captureInfo: CaptureInfo, traceSession: TraceProcessor.Session): List<Measurement> {
		val frames = traceSession.query(
			"""
			select f.on_time_finish as on_time from actual_frame_timeline_slice f join process p using (upid)
			where p.name = '${captureInfo.targetPackageName}'
			""",
		).toList()
		if (frames.isEmpty()) return emptyList()
		val late = frames.count { it.long("on_time") == 0L }
		return listOf(Measurement("jankPercent", 100.0 * late / frames.size))
	}
}
