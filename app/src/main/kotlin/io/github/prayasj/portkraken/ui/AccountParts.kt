package io.github.prayasj.portkraken.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.nayuki.qrcodegen.QrCode
import kotlin.math.floor

internal val FolderIcon: ImageVector by lazy {
    ImageVector.Builder("Folder", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M10,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z"), fill = SolidColor(Color.Black))
        .build()
}

// The stores' own marks (paths from Simple Icons, CC0): they say which account is which.
internal val SteamIcon: ImageVector by lazy {
    ImageVector.Builder("Steam", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M11.979 0C5.678 0 .511 4.86 .022 11.037l6.432 2.658c.545 -.371 1.203 -.59 1.912 -.59 .063 0 .125 .004 .188 .006l2.861 -4.142V8.91c0 -2.495 2.028 -4.524 4.524 -4.524 2.494 0 4.524 2.031 4.524 4.527s-2.03 4.525 -4.524 4.525h-.105l-4.076 2.911c0 .052 .004 .105 .004 .159 0 1.875 -1.515 3.396 -3.39 3.396 -1.635 0 -3.016 -1.173 -3.331 -2.727L.436 15.27C1.862 20.307 6.486 24 11.979 24c6.627 0 11.999 -5.373 11.999 -12S18.605 0 11.979 0zM7.54 18.21l-1.473 -.61c.262 .543 .714 .999 1.314 1.25 1.297 .539 2.793 -.076 3.332 -1.375 .263 -.63 .264 -1.319 .005 -1.949s-.75 -1.121 -1.377 -1.383c-.624 -.26 -1.29 -.249 -1.878 -.03l1.523 .63c.956 .4 1.409 1.5 1.009 2.455 -.397 .957 -1.497 1.41 -2.454 1.012H7.54zm11.415 -9.303c0 -1.662 -1.353 -3.015 -3.015 -3.015 -1.665 0 -3.015 1.353 -3.015 3.015 0 1.665 1.35 3.015 3.015 3.015 1.663 0 3.015 -1.35 3.015 -3.015zm-5.273 -.005c0 -1.252 1.013 -2.266 2.265 -2.266 1.249 0 2.266 1.014 2.266 2.266 0 1.251 -1.017 2.265 -2.266 2.265 -1.253 0 -2.265 -1.014 -2.265 -2.265z"), fill = SolidColor(Color.Black))
        .build()
}

internal val GogIcon: ImageVector by lazy {
    ImageVector.Builder("GOG", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M7.15 15.24H4.36a.4 .4 0 0 0 -.4 .4v2c0 .21 .18 .4 .4 .4h2.8v1.32h-3.5c-.56 0 -1.02 -.46 -1.02 -1.03v-3.39c0 -.56 .46 -1.02 1.03 -1.02h3.48v1.32zM8.16 11.54c0 .58 -.47 1.05 -1.05 1.05H2.63v-1.35h3.78a.4 .4 0 0 0 .4 -.4V6.39a.4 .4 0 0 0 -.4 -.4H4.39a.4 .4 0 0 0 -.41 .4v2.02c0 .23 .18 .4 .4 .4H6v1.35H3.68c-.58 0 -1.05 -.46 -1.05 -1.04V5.68c0 -.57 .47 -1.04 1.05 -1.04H7.1c.58 0 1.05 .47 1.05 1.04v5.86zM21.36 19.36h-1.32v-4.12h-.93a.4 .4 0 0 0 -.4 .4v3.72h-1.33v-4.12h-.93a.4 .4 0 0 0 -.4 .4v3.72h-1.33v-4.42c0 -.56 .46 -1.02 1.03 -1.02h5.61v5.44zM21.37 11.54c0 .58 -.47 1.05 -1.05 1.05h-4.48v-1.35h3.78a.4 .4 0 0 0 .4 -.4V6.39a.4 .4 0 0 0 -.4 -.4h-2.03a.4 .4 0 0 0 -.4 .4v2.02c0 .23 .18 .4 .4 .4h1.62v1.35H16.9c-.58 0 -1.05 -.46 -1.05 -1.04V5.68c0 -.57 .47 -1.04 1.05 -1.04h3.43c.58 0 1.05 .47 1.05 1.04v5.86zM13.72 4.64h-3.44c-.58 0 -1.04 .47 -1.04 1.04v3.44c0 .58 .46 1.04 1.04 1.04h3.44c.57 0 1.04 -.46 1.04 -1.04V5.68c0 -.57 -.47 -1.04 -1.04 -1.04m-.3 1.75v2.02a.4 .4 0 0 1 -.4 .4h-2.03a.4 .4 0 0 1 -.4 -.4V6.4c0 -.22 .17 -.4 .4 -.4H13c.23 0 .4 .18 .4 .4zM12.63 13.92H9.24c-.57 0 -1.03 .46 -1.03 1.02v3.39c0 .57 .46 1.03 1.03 1.03h3.39c.57 0 1.03 -.46 1.03 -1.03v-3.39c0 -.56 -.46 -1.02 -1.03 -1.02m-.3 1.72v2a.4 .4 0 0 1 -.4 .4v-.01H9.94a.4 .4 0 0 1 -.4 -.4v-1.99c0 -.22 .18 -.4 .4 -.4h2c.22 0 .4 .18 .4 .4zM23.49 1.1a1.74 1.74 0 0 0 -1.24 -.52H1.75A1.74 1.74 0 0 0 0 2.33v19.34a1.74 1.74 0 0 0 1.75 1.75h20.5A1.74 1.74 0 0 0 24 21.67V2.33c0 -.48 -.2 -.92 -.51 -1.24m0 20.58a1.23 1.23 0 0 1 -1.24 1.24H1.75A1.23 1.23 0 0 1 .5 21.67V2.33a1.23 1.23 0 0 1 1.24 -1.24h20.5a1.24 1.24 0 0 1 1.24 1.24v19.34z"), fill = SolidColor(Color.Black))
        .build()
}

internal val EpicIcon: ImageVector by lazy {
    ImageVector.Builder("Epic Games", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M3.537 0C2.165 0 1.66 .506 1.66 1.879V18.44a4.262 4.262 0 0 0 .02 .433c.031 .3 .037 .59 .316 .92 .027 .033 .311 .245 .311 .245 .153 .075 .258 .13 .43 .2l8.335 3.491c.433 .199 .614 .276 .928 .27h.002c.314 .006 .495 -.071 .928 -.27l8.335 -3.492c.172 -.07 .277 -.124 .43 -.2 0 0 .284 -.211 .311 -.243 .28 -.33 .285 -.621 .316 -.92a4.261 4.261 0 0 0 .02 -.434V1.879c0 -1.373 -.506 -1.88 -1.878 -1.88zm13.366 3.11h.68c1.138 0 1.688 .553 1.688 1.696v1.88h-1.374v-1.8c0 -.369 -.17 -.54 -.523 -.54h-.235c-.367 0 -.537 .17 -.537 .539v5.81c0 .369 .17 .54 .537 .54h.262c.353 0 .523 -.171 .523 -.54V8.619h1.373v2.143c0 1.144 -.562 1.71 -1.7 1.71h-.694c-1.138 0 -1.7 -.566 -1.7 -1.71V4.82c0 -1.144 .562 -1.709 1.7 -1.709zm-12.186 .08h3.114v1.274H6.117v2.603h1.648v1.275H6.117v2.774h1.74v1.275h-3.14zm3.816 0h2.198c1.138 0 1.7 .564 1.7 1.708v2.445c0 1.144 -.562 1.71 -1.7 1.71h-.799v3.338h-1.4zm4.53 0h1.4v9.201h-1.4zm-3.13 1.235v3.392h.575c.354 0 .523 -.171 .523 -.54V4.965c0 -.368 -.17 -.54 -.523 -.54zm-3.74 10.147a1.708 1.708 0 0 1 .591 .108 1.745 1.745 0 0 1 .49 .299l-.452 .546a1.247 1.247 0 0 0 -.308 -.195 .91 .91 0 0 0 -.363 -.068 .658 .658 0 0 0 -.28 .06 .703 .703 0 0 0 -.224 .163 .783 .783 0 0 0 -.151 .243 .799 .799 0 0 0 -.056 .299v.008a.852 .852 0 0 0 .056 .31 .7 .7 0 0 0 .157 .245 .736 .736 0 0 0 .238 .16 .774 .774 0 0 0 .303 .058 .79 .79 0 0 0 .445 -.116v-.339h-.548v-.565H7.37v1.255a2.019 2.019 0 0 1 -.524 .307 1.789 1.789 0 0 1 -.683 .123 1.642 1.642 0 0 1 -.602 -.107 1.46 1.46 0 0 1 -.478 -.3 1.371 1.371 0 0 1 -.318 -.455 1.438 1.438 0 0 1 -.115 -.58v-.008a1.426 1.426 0 0 1 .113 -.57 1.449 1.449 0 0 1 .312 -.46 1.418 1.418 0 0 1 .474 -.309 1.58 1.58 0 0 1 .598 -.111 1.708 1.708 0 0 1 .045 0zm11.963 .008a2.006 2.006 0 0 1 .612 .094 1.61 1.61 0 0 1 .507 .277l-.386 .546a1.562 1.562 0 0 0 -.39 -.205 1.178 1.178 0 0 0 -.388 -.07 .347 .347 0 0 0 -.208 .052 .154 .154 0 0 0 -.07 .127v.008a.158 .158 0 0 0 .022 .084 .198 .198 0 0 0 .076 .066 .831 .831 0 0 0 .147 .06c.062 .02 .14 .04 .236 .061a3.389 3.389 0 0 1 .43 .122 1.292 1.292 0 0 1 .328 .17 .678 .678 0 0 1 .207 .24 .739 .739 0 0 1 .071 .337v.008a.865 .865 0 0 1 -.081 .382 .82 .82 0 0 1 -.229 .285 1.032 1.032 0 0 1 -.353 .18 1.606 1.606 0 0 1 -.46 .061 2.16 2.16 0 0 1 -.71 -.116 1.718 1.718 0 0 1 -.593 -.346l.43 -.514c.277 .223 .578 .335 .9 .335a.457 .457 0 0 0 .236 -.05 .157 .157 0 0 0 .082 -.142v-.008a.15 .15 0 0 0 -.02 -.077 .204 .204 0 0 0 -.073 -.066 .753 .753 0 0 0 -.143 -.062 2.45 2.45 0 0 0 -.233 -.062 5.036 5.036 0 0 1 -.413 -.113 1.26 1.26 0 0 1 -.331 -.16 .72 .72 0 0 1 -.222 -.243 .73 .73 0 0 1 -.082 -.36v-.008a.863 .863 0 0 1 .074 -.359 .794 .794 0 0 1 .214 -.283 1.007 1.007 0 0 1 .34 -.185 1.423 1.423 0 0 1 .448 -.066 2.006 2.006 0 0 1 .025 0zm-9.358 .025h.742l1.183 2.81h-.825l-.203 -.499H8.623l-.198 .498h-.81zm2.197 .02h.814l.663 1.08 .663 -1.08h.814v2.79h-.766v-1.602l-.711 1.091h-.016l-.707 -1.083v1.593h-.754zm3.469 0h2.235v.658h-1.473v.422h1.334v.61h-1.334v.442h1.493v.658h-2.255zm-5.3 .897l-.315 .793h.624zm-1.145 5.19h8.014l-4.09 1.348z"), fill = SolidColor(Color.Black))
        .build()
}

// Amazon's "a" and smile: its Amazon Games mark is a long wordmark, too small to read here.
internal val AmazonIcon: ImageVector by lazy {
    ImageVector.Builder("Amazon Games", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M.045 18.02c.072 -.116 .187 -.124 .348 -.022c3.636 2.11 7.594 3.166 11.87 3.166c2.852 0 5.668 -.533 8.447 -1.595l.315 -.14c.138 -.06 .234 -.1 .293 -.13c.226 -.088 .39 -.046 .525 .13c.12 .174 .09 .336 -.12 .48c-.256 .19 -.6 .41 -1.006 .654c-1.244 .743 -2.64 1.316 -4.185 1.726a17.617 17.617 0 0 1 -10.951 -.577a17.88 17.88 0 0 1 -5.43 -3.35c-.1 -.074 -.151 -.15 -.151 -.22c0 -.047 .021 -.09 .051 -.13zm6.565 -6.218c0 -1.005 .247 -1.863 .743 -2.577c.495 -.71 1.17 -1.25 2.04 -1.615c.796 -.335 1.756 -.575 2.912 -.72c.39 -.046 1.033 -.103 1.92 -.174v-.37c0 -.93 -.105 -1.558 -.3 -1.875c-.302 -.43 -.78 -.65 -1.44 -.65h-.182c-.48 .046 -.896 .196 -1.246 .46c-.35 .27 -.575 .63 -.675 1.096c-.06 .3 -.206 .465 -.435 .51l-2.52 -.315c-.248 -.06 -.372 -.18 -.372 -.39c0 -.046 .007 -.09 .022 -.15c.247 -1.29 .855 -2.25 1.82 -2.88c.976 -.616 2.1 -.975 3.39 -1.05h.54c1.65 0 2.957 .434 3.888 1.29c.135 .15 .27 .3 .405 .48c.12 .165 .224 .314 .283 .45c.075 .134 .15 .33 .195 .57c.06 .254 .105 .42 .135 .51c.03 .104 .062 .3 .076 .615c.01 .313 .02 .493 .02 .553v5.28c0 .376 .06 .72 .165 1.036c.105 .313 .21 .54 .315 .674l.51 .674c.09 .136 .136 .256 .136 .36c0 .12 -.06 .226 -.18 .314c-1.2 1.05 -1.86 1.62 -1.963 1.71c-.165 .135 -.375 .15 -.63 .045a6.062 6.062 0 0 1 -.526 -.496l-.31 -.347a9.391 9.391 0 0 1 -.317 -.42l-.3 -.435c-.81 .886 -1.603 1.44 -2.4 1.665c-.494 .15 -1.093 .227 -1.83 .227c-1.11 0 -2.04 -.343 -2.76 -1.034c-.72 -.69 -1.08 -1.665 -1.08 -2.94l-.05 -.076zm3.753 -.438c0 .566 .14 1.02 .425 1.364c.285 .34 .675 .512 1.155 .512c.045 0 .106 -.007 .195 -.02c.09 -.016 .134 -.023 .166 -.023c.614 -.16 1.08 -.553 1.424 -1.178c.165 -.28 .285 -.58 .36 -.91c.09 -.32 .12 -.59 .135 -.8c.015 -.195 .015 -.54 .015 -1.005v-.54c-.84 0 -1.484 .06 -1.92 .18c-1.275 .36 -1.92 1.17 -1.92 2.43l-.035 -.02zm9.162 7.027c.03 -.06 .075 -.11 .132 -.17c.362 -.243 .714 -.41 1.05 -.5a8.094 8.094 0 0 1 1.612 -.24c.14 -.012 .28 0 .41 .03c.65 .06 1.05 .168 1.172 .33c.063 .09 .099 .228 .099 .39v.15c0 .51 -.149 1.11 -.424 1.8c-.278 .69 -.664 1.248 -1.156 1.68c-.073 .06 -.14 .09 -.197 .09c-.03 0 -.06 0 -.09 -.012c-.09 -.044 -.107 -.12 -.064 -.24c.54 -1.26 .806 -2.143 .806 -2.64c0 -.15 -.03 -.27 -.087 -.344c-.145 -.166 -.55 -.257 -1.224 -.257c-.243 0 -.533 .016 -.87 .046c-.363 .045 -.7 .09 -1 .135c-.09 0 -.148 -.014 -.18 -.044c-.03 -.03 -.036 -.047 -.02 -.077c0 -.017 .006 -.03 .02 -.063v-.06z"), fill = SolidColor(Color.Black))
        .build()
}

// Material's wand, not Wand's own mark.
private val WandIcon: ImageVector by lazy {
    ImageVector.Builder("Wand", 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes("M7.5,5.6L10,7 8.6,4.5 10,2 7.5,3.4 5,2l1.4,2.5L5,7zM19.5,15.4L17,14l1.4,2.5L17,19l2.5,-1.4L22,19l-1.4,-2.5L22,14zM22,2l-2.5,1.4L17,2l1.4,2.5L17,7l2.5,-1.4L22,7l-1.4,-2.5zM14.37,7.29c-0.39,-0.39 -1.02,-0.39 -1.41,0L1.29,18.96c-0.39,0.39 -0.39,1.02 0,1.41l2.34,2.34c0.39,0.39 1.02,0.39 1.41,0L16.7,11.05c0.39,-0.39 0.39,-1.02 0,-1.41l-2.33,-2.35zM13.34,12.78l-2.12,-2.12 2.44,-2.44 2.12,2.12 -2.44,2.44z"), fill = SolidColor(Color.Black))
        .build()
}

internal fun sourceColor(pane: SourcePane): Color = when (pane) {
    SourcePane.STEAM -> Color(0xFF1F4E79)
    SourcePane.GOG -> Color(0xFF7A2F86)
    SourcePane.EPIC -> Color(0xFF3A3A40)
    SourcePane.AMAZON -> Color(0xFF232F3E)
    SourcePane.WAND -> Color(0xFF5B3FC4)
    SourcePane.ROMM -> Color(0xFF1E6B5C)
    SourcePane.LOCAL, SourcePane.GAMES -> Color(0xFF6B4A1E)
}

/** The store's own mark or a folder; a RomM server has none. */
internal fun sourceIcon(pane: SourcePane): ImageVector? = when (pane) {
    SourcePane.STEAM -> SteamIcon
    SourcePane.GOG -> GogIcon
    SourcePane.EPIC -> EpicIcon
    SourcePane.AMAZON -> AmazonIcon
    SourcePane.WAND -> WandIcon
    SourcePane.ROMM -> null
    SourcePane.LOCAL, SourcePane.GAMES -> FolderIcon
}

/** The tile that stands for a source: the store's mark on a colour of its own, or a folder. */
@Composable
internal fun SourceMark(pane: SourcePane, size: Dp) {
    Box(Modifier.size(size).background(sourceColor(pane), RoundedCornerShape(size / 4)), contentAlignment = Alignment.Center) {
        val mark = sourceIcon(pane)
        if (mark != null) Icon(mark, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
        else Text("R", color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.5f).sp, lineHeight = (size.value * 0.5f).sp)
    }
}

/** The top of a source's page: its tile, its name, how it stands and, for an account, its games in numbers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceHeader(pane: SourcePane, title: String, status: String, on: Boolean, stats: List<Pair<String, String>>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            SourceMark(pane, 64.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (on) Box(Modifier.size(9.dp).background(ReadyGreen, CircleShape))
                    Text(status, style = MaterialTheme.typography.bodyLarge, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (stats.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            stats.forEach { (value, label) ->
                Column {
                    Text(value, style = MaterialTheme.typography.headlineMedium)
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
        }
    }
}

/**
 * A code to scan with another device: big, on white, with what to do beside it (or under it on a
 * narrow screen). While it shows, the screen stays on and at its brightest, so a phone reads it.
 */
@Composable
internal fun QrPanel(link: String, description: String, steps: List<String>, under: @Composable () -> Unit) {
    BrightWhileShown()
    val qr = remember(link) { QrCode.encodeText(link, QrCode.Ecc.MEDIUM) }
    PagePanel { BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
        val beside = maxWidth >= 520.dp
        val side = if (beside) min(320.dp, maxWidth * 0.46f) else min(320.dp, maxWidth)
        val code: @Composable () -> Unit = {
            Canvas(
                Modifier.size(side).background(Color.White, RoundedCornerShape(20.dp)).semantics { contentDescription = description },
            ) {
                // Whole pixels per module, and the four modules of white around it that readers expect.
                val module = floor(size.width / (qr.size + 8)).coerceAtLeast(1f)
                val start = floor((size.width - module * qr.size) / 2)
                for (y in 0 until qr.size) for (x in 0 until qr.size) {
                    if (qr.getModule(x, y)) drawRect(Color.Black, Offset(start + x * module, start + y * module), Size(module, module))
                }
            }
        }
        val text: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                steps.forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(28.dp).background(LocalPalette.current.accent, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = LocalPalette.current.onAccent)
                        }
                        Text(step, Modifier.weight(1f).padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.text)
                    }
                }
                under()
            }
        }
        if (beside) Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            code()
            text(Modifier.weight(1f))
        } else Column(verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            code()
            text(Modifier.fillMaxWidth())
        }
    } }
}

@Composable
private fun BrightWhileShown() {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(view) {
        // In a dialog the light is its own window's to set, not the activity's.
        var parent = view.parent
        while (parent != null && parent !is DialogWindowProvider) parent = parent.parent
        val window = (view as? DialogWindowProvider ?: parent as? DialogWindowProvider)?.window ?: (context as? Activity)?.window
        val before = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        fun light(value: Float) = window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = value } }
        light(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            light(before)
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

/** The pill under a store's art: who is signed in and, then, the account's games in numbers. */
@Composable
internal fun AccountCard(row: SourceRow) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(24.dp)
    val numbers = if (!row.on) "" else listOfNotNull(
        "${row.owned} " + stringResource(R.string.acct_stat_games),
        if (row.family > 0) "${row.family} " + stringResource(R.string.acct_stat_family) else null,
        "${row.ports} " + stringResource(R.string.acct_stat_ports),
    ).joinToString(" \u00b7 ")
    Row(
        Modifier.padding(bottom = 2.dp).fillMaxWidth().heightIn(min = 70.dp)
            .background(Brush.horizontalGradient(listOf(p.secondary, p.rail)), shape).border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SourceMark(row.pane, 46.dp)
        Column(Modifier.weight(1f)) {
            Text(row.status, style = MaterialTheme.typography.labelMedium, color = if (row.expired) p.alert else p.accentText)
            Text(numbers.ifEmpty { row.title }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = p.text)
        }
    }
}

/** A server linked to the kraken, with the server's name and how it stands under them. */
@Composable
internal fun KrakenLink(icon: ImageVector, title: String, state: String) {
    val p = LocalPalette.current
    val short = isShort()
    val tile = if (short) 40.dp else 58.dp
    val clock = rememberClock(waiting = false)
    Column(Modifier.fillMaxWidth().padding(vertical = if (short) 0.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, tile, if (short) 24.dp else 32.dp)
            // Dashes on their way from the server.
            Canvas(Modifier.size(70.dp, 3.dp)) {
                val dash = 5.6.dp.toPx()
                val step = 14.dp.toPx()
                var x = (clock.value / 0.8f % 1f) * step - step
                while (x < size.width) {
                    val from = x.coerceAtLeast(0f)
                    val to = (x + dash).coerceAtMost(size.width)
                    if (to > from) drawRect(p.accentText, Offset(from, 0f), Size(to - from, size.height))
                    x += step
                }
            }
            Box(Modifier.size(tile).background(p.accent, RoundedCornerShape(tile * 0.31f)), contentAlignment = Alignment.Center) {
                Kraken(tile * 0.84f, p.onAccent, p.accent)
            }
        }
        Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp, lineHeight = 25.sp), color = p.text, textAlign = TextAlign.Center)
        Text(state, style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
    }
}

/** The row that signs out of [store], asking first. */
@Composable
internal fun rememberSignOut(store: String, onSignOut: () -> Unit): @Composable () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) ConfirmDialog(
        stringResource(R.string.acct_sign_out_title), stringResource(R.string.acct_sign_out_ask, store),
        stringResource(R.string.steam_sign_out), onConfirm = { asking = false; onSignOut() }, onDismiss = { asking = false },
    )
    val label = stringResource(R.string.steam_sign_out)
    return { PageRow(HugeIcons.Logout, label, onClick = { asking = true }) }
}
