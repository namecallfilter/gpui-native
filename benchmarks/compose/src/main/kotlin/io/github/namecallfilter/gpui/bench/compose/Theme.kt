package io.github.namecallfilter.gpui.bench.compose

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable

/**
 * Material's expressive theme in Material's baseline colors, light or dark as the system is, as `benchmarks/gpui` sets
 * it: the expressive light scheme and, since Material has no expressive dark one, the dark baseline.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BenchTheme(content: @Composable () -> Unit) {
	val colors = if (isSystemInDarkTheme()) darkColorScheme() else expressiveLightColorScheme()
	MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
}
