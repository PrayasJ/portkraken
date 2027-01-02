package io.github.prayasj.portkraken.ui

import app.amphora.sdk.pad.PadTheme
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import app.amphora.sdk.pad.PadFacePicture
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import android.annotation.SuppressLint
import android.content.Context
import android.hardware.input.InputManager
import android.os.CombinedVibration
import android.os.VibrationEffect
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.amphora.sdk.pad.PadBook
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** The controllers connected now, player 1 first. It follows what is plugged in, and [again] after a change here. */
@Composable
internal fun rememberControllers(again: Any? = null): List<InputDevice> {
    val context = LocalContext.current
    var pads by remember(again) { mutableStateOf(PadBook.connected(context)) }
    DisposableEffect(context, again) {
        val manager = context.getSystemService(InputManager::class.java)
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(id: Int) { pads = PadBook.connected(context) }
            override fun onInputDeviceRemoved(id: Int) { pads = PadBook.connected(context) }
            override fun onInputDeviceChanged(id: Int) { pads = PadBook.connected(context) }
        }
        manager.registerInputDeviceListener(listener, null)
        onDispose { manager.unregisterInputDeviceListener(listener) }
    }
    return pads
}

/** What is held down on one controller. */
private data class Held(val buttons: Set<String> = emptySet(), val left: Offset = Offset.Zero, val right: Offset = Offset.Zero, val triggers: Offset = Offset.Zero, val cross: Offset = Offset.Zero)

private enum class PadPage { MAIN, TEST, SCREEN }

/** Who is which player in PC games, whether every button arrives, and how the on-screen controller looks. */
@RequiresApi(31)
@Composable
internal fun ControllersScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var book by remember { mutableStateOf(PadBook.read(context)) }
    val pads = rememberControllers(book)
    var page by remember { mutableStateOf(PadPage.MAIN) }
    val held = remember { mutableStateMapOf<Int, Held>() }
    val first = remember { FocusRequester() }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var look by remember { mutableStateOf(PadTheme.chosen(context)) }
    LifecycleResumeEffect(Unit) {
        look = PadTheme.chosen(context)
        onPauseOrDispose { }
    }
    fun save(new: PadBook) {
        PadBook.write(context, new)
        book = new
    }
    fun back() { page = PadPage.MAIN }
    PageDialog(onDismissRequest = { if (page != PadPage.MAIN) back() else onDismiss() }) {
        // The gamepad starts on the way back; the test takes the controllers for itself.
        LaunchedEffect(page) {
            if (page == PadPage.TEST) return@LaunchedEffect
            delay(250)
            runCatching { first.requestFocus() }
        }
        key(page) {
            when (page) {
                PadPage.MAIN -> {
                    val title = stringResource(R.string.set_controllers)
                    PageScreen(title, onDismiss, first) {
                        PageBanner(title, HugeIcons.Pad)
                        PageBody {
                            Players(pads) { chosen = it }
                            val swap = stringResource(R.string.pads_swap)
                            val swapHelp = stringResource(R.string.pads_swap_help)
                            val swaps = pads.mapIndexed { n, pad ->
                                // With several, each says whose it is.
                                val help = if (pads.size > 1) stringResource(R.string.pads_player, n + 1) + " \u00b7 " + swapHelp else swapHelp
                                val row: @Composable () -> Unit = {
                                    PageSwitchRow(HugeIcons.Swap, swap, help, pad.descriptor in book.swapped) { save(book.swap(pad.descriptor, it)) }
                                }
                                row
                            }
                            val vibrate = stringResource(R.string.pads_vibrate)
                            val vibrateHelp = stringResource(R.string.pads_vibrate_help)
                            val test = stringResource(R.string.pads_test)
                            val testHelp = stringResource(R.string.ctl_hold_b)
                            val screen = stringResource(R.string.settings_pad_look)
                            val screenHelp = stringResource(R.string.ctl_screen_help)
                            PageList(
                                swaps + listOf<@Composable () -> Unit>(
                                    { PageSwitchRow(HugeIcons.Vibrate, vibrate, vibrateHelp, book.vibrate) { save(book.copy(vibrate = it)) } },
                                    { PageRow(HugeIcons.Joystick, test, testHelp, onClick = { held.clear(); page = PadPage.TEST }) },
                                    { PageRow(HugeIcons.Tap, screen, screenHelp, onClick = { page = PadPage.SCREEN }) },
                                ),
                            )
                        }
                    }
                }
                PadPage.TEST -> {
                    val title = stringResource(R.string.pads_test)
                    PageScreen(title, ::back, onClose = onDismiss) {
                        // At the top, so taking the focus does not scroll the page.
                        if (pads.isNotEmpty()) AndroidView({ ProbeView(it, held) { back() } }, Modifier.size(1.dp))
                        PageBanner(title, HugeIcons.Joystick)
                        PageBody {
                            if (pads.isEmpty()) {
                                DrawnPad({ false })
                                PageNote(stringResource(R.string.pads_none))
                            } else {
                                pads.forEachIndexed { n, pad ->
                                    if (pads.size > 1) PageNote(stringResource(R.string.pads_player, n + 1) + " \u00b7 " + pad.name)
                                    Pressed(held[pad.id] ?: Held())
                                }
                                PageNote(stringResource(R.string.ctl_lights))
                            }
                        }
                    }
                }
                PadPage.SCREEN -> {
                    val title = stringResource(R.string.settings_pad_look)
                    fun choose(theme: PadTheme) {
                        look = theme
                        PadTheme.choose(context, theme)
                    }
                    PageScreen(title, ::back, first, onClose = onDismiss) {
                        PageBanner(title, HugeIcons.Tap)
                        PageBody {
                            DrawnPad({ false }, look = look)
                            Looks(look, ::choose)
                            val names = PadTheme.entries.map { stringResource(it.label) }
                            val label = stringResource(R.string.ctl_look)
                            PageList(listOf { PagePickRow(HugeIcons.Brush, label, names, look.ordinal) { choose(PadTheme.entries[it]) } })
                            PageNote(stringResource(R.string.pads_screen))
                            PageNote(stringResource(R.string.ctl_in_game))
                        }
                    }
                }
            }
        }
        chosen?.let { n ->
            val pad = pads.getOrNull(n) ?: return@let
            val up = stringResource(R.string.pads_up)
            val buzz = stringResource(R.string.pads_shake)
            AlertDialog(
                onDismissRequest = { chosen = null },
                title = { Text(stringResource(R.string.pads_player, n + 1)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(pad.name)
                        val rows = buildList<@Composable () -> Unit> {
                            if (n > 0) add {
                                PageRow(HugeIcons.Up, up, onClick = {
                                    save(book.ordered(pads.map { it.descriptor }.toMutableList().apply { add(n - 1, removeAt(n)) }))
                                    chosen = null
                                })
                            }
                            if (pad.vibratorManager.vibratorIds.isNotEmpty()) add { PageRow(HugeIcons.Vibrate, buzz, onClick = { shake(pad) }) }
                        }
                        if (rows.isNotEmpty()) PageList(rows)
                    }
                },
                confirmButton = { TextButton(onClick = { chosen = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}

/** A tile for each player: who has a controller, and the places still free. */
@Composable
private fun Players(pads: List<InputDevice>, onPick: (Int) -> Unit) {
    val p = LocalPalette.current
    val across = if (LocalConfiguration.current.screenWidthDp >= 700) 4 else 2
    val shape = RoundedCornerShape(20.dp)
    (0 until maxOf(4, pads.size)).chunked(across).forEach { line ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { n ->
                val pad = pads.getOrNull(n)
                val tile = Modifier.weight(1f).fillMaxHeight()
                val look = if (pad != null) {
                    tile.pressable(20.dp) { onPick(n) }
                        .background(Brush.linearGradient(0f to p.secondary, 0.7f to p.surface, 1f to p.surface), shape).border(1.dp, p.accent, shape)
                } else {
                    tile.drawBehind {
                        val width = 2.dp.toPx()
                        drawRoundRect(
                            p.raised, Offset(width / 2, width / 2), Size(size.width - width, size.height - width), CornerRadius(20.dp.toPx()),
                            style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
                        )
                    }
                }
                val ink = if (pad != null) p.text else p.muted
                Column(
                    look.padding(horizontal = 6.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(if (pad != null) HugeIcons.Pad else HugeIcons.Add, contentDescription = null, tint = ink, modifier = Modifier.size(30.dp))
                    Text(stringResource(R.string.pads_player, n + 1), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = ink)
                    Text(
                        // With one controller, a second player has the on-screen one.
                        pad?.name ?: stringResource(if (n == 1 && pads.size == 1) R.string.ctl_or_screen else R.string.ctl_connect),
                        style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The looks of the on-screen controller, each with its four buttons. It can also be changed in a game's menu. */
@Composable
private fun Looks(picked: PadTheme, onPick: (PadTheme) -> Unit) {
    val p = LocalPalette.current
    val across = if (isShort()) 6 else 3
    val shape = RoundedCornerShape(18.dp)
    PadTheme.entries.chunked(across).forEach { line ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { theme ->
                val on = theme == picked
                Column(
                    Modifier.weight(1f).semantics { selected = on }.pressable(18.dp, Role.RadioButton) { onPick(theme) }
                        .background(if (on) p.secondary else p.surface, shape).border(2.dp, if (on) p.accentText else p.raised, shape)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PadFacePicture(theme, Modifier.size(54.dp))
                    Text(stringResource(theme.label), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@RequiresApi(31)
private fun shake(pad: InputDevice) =
    pad.vibratorManager.vibrate(CombinedVibration.createParallel(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE)))

@Composable
private fun Pressed(held: Held) {
    DrawnPad({ name ->
        name in held.buttons || name == "LT" && held.triggers.x > 0.1f || name == "RT" && held.triggers.y > 0.1f ||
            name == "\u2190" && held.cross.x < -0.5f || name == "\u2192" && held.cross.x > 0.5f || name == "\u2191" && held.cross.y < -0.5f || name == "\u2193" && held.cross.y > 0.5f
    }, held.left, held.right)
}

private val KEYS = linkedMapOf(
    KeyEvent.KEYCODE_BUTTON_A to "A", KeyEvent.KEYCODE_BUTTON_B to "B", KeyEvent.KEYCODE_BUTTON_X to "X", KeyEvent.KEYCODE_BUTTON_Y to "Y",
    KeyEvent.KEYCODE_BUTTON_L1 to "LB", KeyEvent.KEYCODE_BUTTON_R1 to "RB", KeyEvent.KEYCODE_BUTTON_L2 to "LT", KeyEvent.KEYCODE_BUTTON_R2 to "RT",
    KeyEvent.KEYCODE_BUTTON_THUMBL to "L3", KeyEvent.KEYCODE_BUTTON_THUMBR to "R3", KeyEvent.KEYCODE_BUTTON_SELECT to "Back", KeyEvent.KEYCODE_BUTTON_START to "Start",
    KeyEvent.KEYCODE_DPAD_UP to "\u2191", KeyEvent.KEYCODE_DPAD_DOWN to "\u2193", KeyEvent.KEYCODE_DPAD_LEFT to "\u2190", KeyEvent.KEYCODE_DPAD_RIGHT to "\u2192",
)

/** Takes everything the controllers send, so that nothing on the page is pressed by the test. Holding B ends it. */
@SuppressLint("ViewConstructor")
private class ProbeView(context: Context, private val held: MutableMap<Int, Held>, private val onEnd: () -> Unit) : View(context) {
    private val end = Runnable { onEnd() }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post { requestFocus() }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(end)
        super.onDetachedFromWindow()
    }

    override fun onKeyDown(code: Int, event: KeyEvent): Boolean = key(code, event, true) || super.onKeyDown(code, event)
    override fun onKeyUp(code: Int, event: KeyEvent): Boolean = key(code, event, false) || super.onKeyUp(code, event)

    private fun key(code: Int, event: KeyEvent, down: Boolean): Boolean {
        val name = KEYS[code] ?: return false
        if (event.repeatCount > 0) return true
        if (code == KeyEvent.KEYCODE_BUTTON_B) { removeCallbacks(end); if (down) postDelayed(end, HOLD_MS) }
        val now = held[event.deviceId] ?: Held()
        held[event.deviceId] = now.copy(buttons = if (down) now.buttons + name else now.buttons - name)
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.onGenericMotionEvent(event)
        fun axis(n: Int) = event.getAxisValue(n)
        val z = event.device?.getMotionRange(MotionEvent.AXIS_Z) != null
        held[event.deviceId] = (held[event.deviceId] ?: Held()).copy(
            left = Offset(axis(MotionEvent.AXIS_X), axis(MotionEvent.AXIS_Y)),
            right = if (z) Offset(axis(MotionEvent.AXIS_Z), axis(MotionEvent.AXIS_RZ)) else Offset(axis(MotionEvent.AXIS_RX), axis(MotionEvent.AXIS_RY)),
            triggers = Offset(maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)), maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS))),
            cross = Offset(axis(MotionEvent.AXIS_HAT_X), axis(MotionEvent.AXIS_HAT_Y)),
        )
        return true
    }

    private companion object { const val HOLD_MS = 1200L }
}
