package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Whether the app's window is taller than wide, measured; null outside [ProvidePortrait]. */
private val LocalPortrait = compositionLocalOf<Boolean?> { null }

/** Whether the app's window is wide enough to stand the tabs at its side, measured like [LocalPortrait]. */
private val LocalWide = compositionLocalOf<Boolean?> { null }

private val WIDE = 700.dp

/**
 * Whether the screen is taller than it is wide. The styles were drawn for landscape handhelds;
 * in portrait they stack what they put side by side, so nothing gets squeezed into a sliver.
 */
@Composable
internal fun isPortrait(): Boolean {
    LocalPortrait.current?.let { return it }
    val configuration = LocalConfiguration.current
    return configuration.screenWidthDp < configuration.screenHeightDp
}

/**
 * Measures the window and tells [isPortrait] what it is. The activity handles rotation itself
 * and its context is wrapped for the app language, so the configuration Compose sees could keep
 * the old orientation after turning the device: the layout stayed in landscape until a restart.
 */
@Composable
internal fun ProvidePortrait(content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalPortrait provides (maxWidth < maxHeight), LocalWide provides (maxWidth >= WIDE), content = content)
    }
}

@Composable
internal fun isWide(): Boolean = LocalWide.current ?: (LocalConfiguration.current.screenWidthDp >= WIDE.value)

/** Whether the tabs lie under the screen: only held upright and narrow. Otherwise they stand at its side. */
@Composable
internal fun hasBottomBar(): Boolean = isPortrait() && !isWide()

/** The room left and right of a tab's page. */
@Composable
internal fun tabSide(): Dp = if (isWide()) 22.dp else if (isPortrait()) 12.dp else 26.dp

/** The same for the title bar over it, which on a wide screen runs nearer the edges than the page. */
@Composable
internal fun barSide(): Dp = if (isWide()) 10.dp else tabSide()
