package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlin.math.PI
import kotlin.math.cos

/* Loading, empty and error: the kraken, a word on what happened, and what can be done. */

/** How the kraken takes it: waiting, asleep over nothing, or upset. */
internal enum class KrakenMood { WAVE, SLEEP, BAD }

/** The app's mark in its mood: rings going out while it waits, floating in its sleep, shaking at an error. */
@Composable
internal fun KrakenMark(mood: KrakenMood) {
    val p = LocalPalette.current
    val low = isShort()
    val clock = rememberClock(waiting = mood == KrakenMood.WAVE)
    val mark = if (low) 58.dp else 76.dp
    Box(Modifier.size(if (low) 96.dp else 132.dp), contentAlignment = Alignment.Center) {
        if (mood == KrakenMood.WAVE) Canvas(Modifier.fillMaxSize()) {
            val base = size.minDimension / 2 - 18.dp.toPx()
            repeat(3) { i ->
                val t = clock.value - i * 0.6f
                if (t >= 0f) {
                    val v = (t % 1.8f) / 1.8f
                    val out = 1 - (1 - v) * (1 - v)
                    drawCircle(p.accent, base * (0.7f + 0.8f * out), alpha = 0.9f * (1 - out), style = Stroke(2.dp.toPx()))
                }
            }
        }
        val filter = remember(mood) { if (mood == KrakenMood.BAD) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.4f) }) else null }
        Box(
            Modifier.graphicsLayer {
                when (mood) {
                    KrakenMood.SLEEP -> {
                        alpha = 0.55f
                        translationY = -4.dp.toPx() * (1 - cos(clock.value / 3f * 2 * PI.toFloat()))
                    }
                    KrakenMood.BAD -> rotationZ = keys(
                        clock.value % 2.4f, 0f to 0f, 0.096f to -8f, 0.192f to 8f, 0.288f to -8f, 0.384f to 8f, 0.48f to 0f,
                    )
                    KrakenMood.WAVE -> Unit
                }
            }.size(mark).clip(RoundedCornerShape(mark * 0.26f)),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, colorFilter = filter, modifier = Modifier.fillMaxSize())
            // The launcher's drawing leaves a wide margin; the mark fills its square more.
            Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, colorFilter = filter, modifier = Modifier.requiredSize(mark * 1.22f))
        }
    }
}

/**
 * A whole state: the kraken, [title], [text] and up to two keys side by side, each given a
 * weight. [scroll] is off inside a list that scrolls by itself.
 */
@Composable
internal fun KrakenState(
    mood: KrakenMood, title: String, text: String?, modifier: Modifier = Modifier, scroll: Boolean = true,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (isShort()) 2.dp else 6.dp),
        ) {
            KrakenMark(mood)
            StateWords(title, text)
            if (actions != null) CompositionLocalProvider(LocalFlatKeys provides true) {
                Row(Modifier.padding(top = if (isShort()) 6.dp else 14.dp).widthIn(max = 340.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
            }
        }
    }
}

@Composable
internal fun StateWords(title: String, text: String?) {
    val p = LocalPalette.current
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp), color = p.text, textAlign = TextAlign.Center)
    if (text != null) Text(text, Modifier.widthIn(max = 300.dp), style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center)
}

/** Three covers fanned out, over a pop-up that is not about one game. */
@Composable
internal fun CoverFan(modifier: Modifier = Modifier) {
    val all = LocalBannerPorts.current
    val ports = remember(all) { all.filter { it.art?.covers.orEmpty().isNotEmpty() }.drop(3).take(3) }
    if (ports.size < 3) return
    val low = isShort()
    Row(modifier.height(if (low) 106.dp else 150.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((-24).dp)) {
        ports.forEachIndexed { i, port ->
            PortCover(
                port,
                Modifier.zIndex(if (i == 1) 1f else 0f).graphicsLayer {
                    rotationZ = (i - 1) * 10f
                    translationY = if (i == 1) -10.dp.toPx() else 0f
                }.width(if (low) 64.dp else 92.dp),
            )
        }
    }
}

/** The library before it has anything to show: its bar, and [content] under it. */
@Composable
internal fun LibraryStateScreen(content: @Composable (Modifier) -> Unit) {
    val p = LocalPalette.current
    val portrait = isPortrait()
    val side = if (portrait) 12.dp else 26.dp
    Column(
        Modifier.fillMaxSize().background(p.night)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(if (portrait) WindowInsetsSides.Horizontal + WindowInsetsSides.Top else WindowInsetsSides.Vertical + WindowInsetsSides.End)),
    ) {
        Row(
            Modifier.padding(start = side, end = side, top = 8.dp).fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.line, CircleShape)
                .heightIn(min = 56.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (portrait) {
                KrakenTile()
                Spacer(Modifier.width(10.dp))
            }
            Text(stringResource(R.string.library_tab), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1)
            DownloadKey()
        }
        content(Modifier.weight(1f).fillMaxWidth())
    }
}
