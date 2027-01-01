package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** The catalog's ports, for the covers behind a banner. */
internal val LocalBannerPorts = staticCompositionLocalOf<List<Port>> { emptyList() }

/** Runs [by] past both sides of a padded column. */
internal fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val placed = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + 2 * extra, maxWidth = constraints.maxWidth + 2 * extra))
    layout(constraints.maxWidth, placed.height) { placed.place(-extra, 0) }
}

/** The top of a screen that is not a game's: a tilted row of covers, and on it the screen's mark and name. */
@Composable
internal fun ArtBanner(title: String, icon: ImageVector, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, focus: FocusRequester? = null) {
    val p = LocalPalette.current
    val ports = LocalBannerPorts.current
    // A different stretch of the catalog behind each screen.
    val covers = remember(ports, title) {
        val all = ports.filter { it.art?.covers.orEmpty().isNotEmpty() }
        if (all.isEmpty()) all else List(minOf(7, all.size)) { all[((title.hashCode() and 0x7fffffff) + it) % all.size] }
    }
    Box(modifier.fillMaxWidth().height(if (isPortrait()) 170.dp else 110.dp).clipToBounds().background(p.surface)) {
        Row(
            Modifier.matchParentSize().wrapContentWidth(unbounded = true).graphicsLayer { rotationZ = -8f; scaleX = 1.15f; scaleY = 1.15f },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) { covers.forEach { PortCover(it, Modifier.size(96.dp, 144.dp)) } }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.night.copy(alpha = 0.45f), p.night))))
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.padding(12.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).focusRing(KeyShape)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(38.dp).background(p.secondary, KeyShape), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = p.onAccent) }
            Column {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A whole screen over the one under it, headed by an [ArtBanner]. */
@Composable
internal fun BannerScreen(title: String, icon: ImageVector, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(LocalPalette.current.night).imePadding().verticalScroll(rememberScrollState())) {
            ArtBanner(title, icon, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)), onBack = onDismiss)
            Column(
                Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(18.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
            )
        }
    }
}
