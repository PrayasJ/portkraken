package io.github.prayasj.portkraken.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Box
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

/** Whether the tabs float under the screen: held upright, whatever the width. Otherwise they stand at its side. */
@Composable
internal fun hasBottomBar(): Boolean = isPortrait()

/** The room left and right of a tab's page. */
@Composable
internal fun tabSide(): Dp = if (isWide()) 22.dp else if (isPortrait()) 12.dp else 26.dp

/** The same for the title bar over it, which on a wide screen runs nearer the edges than the page. */
@Composable
internal fun barSide(): Dp = if (isWide()) 10.dp else tabSide()

/** How much of the screen's foot the floating tabs cover: lists leave this much under their last line. */
internal val LocalBarRoom = compositionLocalOf { 0.dp }

/** [content] over the whole screen, with [bar] floating over its foot. */
@Composable
internal fun FloatingBar(bar: (@Composable () -> Unit)?, content: @Composable BoxScope.() -> Unit) {
    var height by remember { mutableStateOf(0) }
    val room = if (bar == null) 0.dp else with(LocalDensity.current) { height.toDp() }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBarRoom provides room) { content() }
        if (bar != null) Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { height = it.height }) { bar() }
    }
}
