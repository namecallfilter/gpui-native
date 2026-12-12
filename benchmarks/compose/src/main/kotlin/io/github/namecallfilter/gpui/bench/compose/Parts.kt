package io.github.namecallfilter.gpui.bench.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest

/**
 * An avatar [size] across of [initials], on the primary, secondary or tertiary container color as [tone] is 0, 1 or 2,
 * or more, round again.
 */
@Composable
fun Avatar(initials: String, tone: Int, size: Dp) {
	val scheme = MaterialTheme.colorScheme
	val (container, on) = when (tone % 3) {
		0 -> scheme.primaryContainer to scheme.onPrimaryContainer
		1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
		else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
	}
	Box(
		Modifier.size(size).clip(CircleShape).background(container).clearAndSetSemantics {},
		contentAlignment = Alignment.Center,
	) {
		Text(initials, color = on, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Medium)
	}
}

/**
 * The story's artwork, covering its element, on a placeholder color until it loads. The artwork is in the APK, so the
 * image loader keeps it in memory only, as gpui-native's host keeps it for `ImageCachePolicy::Memory`.
 */
@Composable
fun Picture(story: Story, modifier: Modifier) {
	val context = LocalContext.current
	val request = remember(story.slug) {
		ImageRequest.Builder(context).data(story.image).diskCachePolicy(CachePolicy.DISABLED).build()
	}
	AsyncImage(
		request,
		contentDescription = null,
		modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
		contentScale = ContentScale.Crop,
	)
}

/** An icon button in gpui-native's standard icon button's color, the on surface variant role. */
@Composable
fun StandardIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
	val colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
	IconButton(onClick, Modifier.labeled(label), colors = colors) {
		Icon(icon, null)
	}
}

/**
 * Shows UiAutomator the test tags in a window's composition as resource names, by which it finds gpui-native's elements.
 * A sheet is a window of its own, so it is tagged again.
 */
@OptIn(ExperimentalComposeUiApi::class)
val Tagged = Modifier.semantics { testTagsAsResourceId = true }

/**
 * Labels a button itself, as gpui-native's icon buttons are, rather than the icon in it, which Compose shows
 * accessibility services as a node of its own that is never disabled.
 */
fun Modifier.labeled(label: String) = semantics { contentDescription = label }
