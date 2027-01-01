package io.github.prayasj.portkraken.ui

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

/** Who is which player in PC games, and whether every button arrives. */
@RequiresApi(31)
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ControllersScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPalette.current
    var book by remember { mutableStateOf(PadBook.read(context)) }
    val pads = rememberControllers(book)
    var testing by remember { mutableStateOf(false) }
    val held = remember { mutableStateMapOf<Int, Held>() }
    fun save(new: PadBook) {
        PadBook.write(context, new)
        book = new
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(p.night), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 752.dp).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ArtBanner(stringResource(R.string.pads_title), TuneIcon, Modifier.bleed(16.dp), onBack = onDismiss)
                Text(stringResource(R.string.pads_help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                if (pads.isEmpty()) NothingHere(stringResource(R.string.pads_none))
                pads.forEachIndexed { n, pad ->
                    KrakenPanel(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.pads_player, n + 1), style = MaterialTheme.typography.titleMedium, color = p.text)
                                Text(pad.name, style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (pad.vibratorManager.vibratorIds.isNotEmpty()) TextButton(onClick = { shake(pad) }) { Text(stringResource(R.string.pads_shake)) }
                            if (n > 0) OutlinedButton(onClick = {
                                save(book.ordered(pads.map { it.descriptor }.toMutableList().apply { add(n - 1, removeAt(n)) }))
                            }) { Text(stringResource(R.string.pads_up)) }
                        }
                        if (testing) Pressed(held[pad.id] ?: Held())
                        else {
                            val on = pad.descriptor in book.swapped
                            Row(
                                Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { save(book.swap(pad.descriptor, it)) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.pads_swap), style = MaterialTheme.typography.bodyLarge, color = p.text)
                                    Text(stringResource(R.string.pads_swap_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
                                }
                                KrakenSwitch(on)
                            }
                        }
                    }
                }
                if (pads.isNotEmpty()) {
                    if (testing) {
                        Text(stringResource(R.string.pads_test_end), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                        AndroidView({ ProbeView(it, held) { testing = false } }, Modifier.size(1.dp))
                    }
                    Button(onClick = { held.clear(); testing = !testing }) { Text(stringResource(if (testing) R.string.pads_test_stop else R.string.pads_test)) }
                }
                Text(stringResource(R.string.pads_screen), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        }
    }
}

@RequiresApi(31)
private fun shake(pad: InputDevice) =
    pad.vibratorManager.vibrate(CombinedVibration.createParallel(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE)))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pressed(held: Held) {
    val p = LocalPalette.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KEYS.values.forEach { name ->
            val on = name in held.buttons || name == "LT" && held.triggers.x > 0.1f || name == "RT" && held.triggers.y > 0.1f ||
                name == "\u2190" && held.cross.x < -0.5f || name == "\u2192" && held.cross.x > 0.5f || name == "\u2191" && held.cross.y < -0.5f || name == "\u2193" && held.cross.y > 0.5f
            Tag(name, color = if (on) p.accent else p.raised, textColor = if (on) p.onAccent else p.text)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { Stick(held.left); Stick(held.right) }
}

@Composable
private fun Stick(at: Offset) {
    val p = LocalPalette.current
    Canvas(Modifier.size(72.dp)) {
        drawCircle(p.raised)
        drawCircle(if (at.getDistance() > 0.15f) p.accent else p.muted, radius = size.width * 0.16f, center = center + at * (size.width * 0.34f))
    }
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
