package io.github.namecallfilter.gpui.bench.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable

// Expressive light scheme and baseline dark (Material has no expressive dark), matching benchmarks/gpui.
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BenchTheme(content: @Composable () -> Unit) {
	val colors = if (isSystemInDarkTheme()) darkColorScheme() else expressiveLightColorScheme()
	MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
}
