package dev.readaloud.ui.voice

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A control the screen's own touch handling can find, speak and activate. */
class VoiceTarget internal constructor() {
    var label: String = ""
        internal set
    var hint: String? = null
        internal set
    internal var bounds: Rect = Rect.Zero
    internal var onActivate: () -> Unit = {}
    internal var onHold: ((Offset) -> Boolean)? = null
}

/** The targets on one VoiceScreen, and which one has focus (shown with a white outline). */
class VoiceTargets {
    private val targets = LinkedHashMap<Any, VoiceTarget>()
    var focused by mutableStateOf<VoiceTarget?>(null)
        internal set

    internal fun add(key: Any, t: VoiceTarget) {
        targets[key] = t
    }

    internal fun remove(key: Any) {
        targets.remove(key)?.let { if (focused === it) focused = null }
    }

    /** Topmost (last added) target containing [p], in root coordinates. */
    internal fun hit(p: Offset): VoiceTarget? = targets.values.lastOrNull { it.bounds.contains(p) }
}

val LocalVoiceTargets = staticCompositionLocalOf { VoiceTargets() }

/**
 * Makes this element a self-voicing control: found by touch exploration, activated per
 * [ActivationMode], and exposed to TalkBack as a button with the same label and actions.
 */
@Composable
fun Modifier.voiceTarget(
    label: String,
    hint: String? = null,
    /** Extra named actions, offered by TalkBack's actions menu in place of screen gestures. */
    actions: List<Pair<String, () -> Unit>> = emptyList(),
    /** For a finger held here, at a place in root coordinates. False gives the help as usual. */
    onHold: ((Offset) -> Boolean)? = null,
    onActivate: () -> Unit
): Modifier {
    val targets = LocalVoiceTargets.current
    val speaker = LocalSpeaker.current
    val key = remember { Any() }
    val target = remember { VoiceTarget() }
    SideEffect {
        target.label = label
        target.hint = hint
        target.onActivate = onActivate
        target.onHold = onHold
    }
    DisposableEffect(targets) {
        targets.add(key, target)
        onDispose { targets.remove(key) }
    }
    return this
        .onGloballyPositioned { target.bounds = it.boundsInRoot() }
        .semantics(mergeDescendants = true) {
            contentDescription = label
            role = Role.Button
            onClick(label) {
                onActivate()
                true
            }
            if (hint != null) {
                onLongClick("Help") {
                    speaker.speak(hint)
                    true
                }
            }
            if (actions.isNotEmpty()) {
                customActions = actions.map { (name, run) ->
                    CustomAccessibilityAction(name) {
                        run()
                        true
                    }
                }
            }
        }
}

/**
 * A screen that speaks for itself. When it opens it says [title] and [hint]. All touch handling
 * is here, at screen level, so sliding a finger across the screen speaks each control it reaches
 * (explore by touch, without TalkBack).
 *
 * Gestures, in both activation modes:
 * - Rest a finger on a control: its name after 200 ms, its help after [VoiceSettings.helpHoldMillis].
 *   A control may do something of its own instead of the help (hold a line of text to copy it).
 * - Slide: each control the finger reaches is focused and its name spoken. Lifting does nothing.
 *
 * [ActivationMode.TAP]: a quick tap (shorter than the long-press timeout, no sliding) acts.
 *
 * With sounds turned off (and not in double tap mode) names are not spoken; only the help is, when
 * a finger rests on a control.
 *
 * [ActivationMode.DOUBLE_TAP]: a quick tap focuses a control and speaks it, but only once the
 * double-tap window has passed; a second tap inside the window instead acts on the control that
 * was focused before, wherever it lands (as TalkBack does).
 */
@Composable
fun VoiceScreen(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    gestures: ScreenGestures? = null,
    announce: Boolean = true,
    content: @Composable () -> Unit
) {
    val currentGestures by rememberUpdatedState(gestures)
    val speaker = LocalSpeaker.current
    val feedback = LocalFeedback.current
    val settings by rememberUpdatedState(LocalVoiceSettings.current)
    val targets = remember { VoiceTargets() }
    val scope = rememberCoroutineScope()
    var origin by remember { mutableStateOf(Offset.Zero) }

    // With TalkBack on, TalkBack announces the screen (paneTitle) and handles all touch.
    val screenReader = LocalScreenReader.current
    LaunchedEffect(title) {
        if (announce && !screenReader && settings.speaksControls) speaker.speak("$title. $hint")
    }

    fun focusAndSpeak(t: VoiceTarget) {
        if (targets.focused !== t) feedback.haptic(Feedback.Haptic.TICK)
        targets.focused = t
        if (settings.speaksControls) speaker.speak(t.label)
    }

    val touch =
        if (screenReader) {
            Modifier.semantics { paneTitle = title }
        } else {
            Modifier.pointerInput(targets) {
                // Kept across gestures, for double taps.
                var lastTapUp: Long? = null
                var pendingFocus: Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val mode = settings.activationMode
                    val window = viewConfiguration.doubleTapTimeoutMillis
                    val secondTap =
                        mode == ActivationMode.DOUBLE_TAP &&
                            lastTapUp?.let { down.uptimeMillis - it < window } == true
                    if (secondTap) pendingFocus?.cancel()

                    var current = targets.hit(down.position + origin)
                    if (current != null && !secondTap) {
                        feedback.haptic(Feedback.Haptic.TICK)
                        if (mode == ActivationMode.TAP) targets.focused = current
                    }
                    var spoken = false
                    var moved = false
                    var helped = false
                    var multiTouch = false
                    val swipeMin = SWIPE_MIN_DP.dp.toPx()

                    // Time since touch-down: from event times while the finger moves, and from
                    // 50 ms timeouts while it rests (no events arrive then).
                    var elapsed = 0L
                    while (true) {
                        val event = withTimeoutOrNull(50) { awaitPointerEvent() }
                        val change = event?.changes?.firstOrNull { it.id == down.id }
                        if (event != null && change == null) break
                        elapsed = if (change != null) change.uptimeMillis - down.uptimeMillis else elapsed + 50

                        if (event != null && event.changes.count { it.pressed } >= 2) multiTouch = true
                        if (multiTouch) {
                            // Two fingers: not exploring or activating; a quick two-finger tap only.
                            if (event != null && event.changes.none { it.pressed }) {
                                if (elapsed <
                                    viewConfiguration.longPressTimeoutMillis
                                ) {
                                    currentGestures?.onTwoFingerTap?.invoke()
                                }
                                break
                            }
                            if (change != null && !change.pressed && event.changes.none { it.pressed }) break
                            continue
                        }

                        if (change != null && !change.pressed) {
                            val d = change.position - down.position
                            val swipe =
                                currentGestures?.let { g ->
                                    swipeDirection(d, elapsed, swipeMin)?.let { dir -> g.onSwipe(dir) }
                                } == true
                            if (swipe) {
                                feedback.haptic(Feedback.Haptic.CLICK)
                                lastTapUp = null
                                break
                            }
                            val isTap = !moved && !helped && elapsed < viewConfiguration.longPressTimeoutMillis
                            val tapped = current
                            when {
                                !isTap -> lastTapUp = null

                                mode == ActivationMode.TAP -> tapped?.let { activate(it, feedback) }

                                secondTap -> {
                                    lastTapUp = null
                                    targets.focused?.let { activate(it, feedback) }
                                }

                                else -> {
                                    lastTapUp = change.uptimeMillis
                                    if (tapped != null && !spoken) {
                                        pendingFocus =
                                            scope.launch {
                                                delay(window)
                                                focusAndSpeak(tapped)
                                            }
                                    }
                                }
                            }
                            break
                        }

                        if (change != null) {
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                            }
                            val t = targets.hit(change.position + origin)
                            if (moved && t !== current) {
                                current = t
                                if (t != null) {
                                    focusAndSpeak(t)
                                    spoken = true
                                }
                            }
                        }

                        val t = current
                        if (t != null && !moved && !secondTap) {
                            if (!spoken && elapsed >= NAME_AFTER_MS) {
                                focusAndSpeak(t)
                                spoken = true
                            }
                            if (!helped && elapsed >= settings.helpHoldMillis) {
                                helped = true
                                feedback.haptic(Feedback.Haptic.LONG)
                                if (t.onHold?.invoke(down.position + origin) != true) speaker.speak(t.hint ?: t.label)
                            }
                        }
                    }
                }
            }
        }
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }.then(touch)) {
        CompositionLocalProvider(LocalVoiceTargets provides targets) { content() }
    }
}

private fun activate(t: VoiceTarget, feedback: Feedback) {
    feedback.haptic(Feedback.Haptic.CLICK)
    t.onActivate()
}

private const val NAME_AFTER_MS = 200L
private const val SWIPE_MIN_DP = 80
private const val SWIPE_MAX_MS = 500L

enum class Swipe { LEFT, RIGHT, UP, DOWN }

/**
 * Screen-wide gestures. [onSwipe] returns true if it handled the swipe. A swipe is a fast,
 * mostly straight stroke: at least 80 dp in under half a second; slow slides explore instead.
 */
class ScreenGestures(val onSwipe: (Swipe) -> Boolean = { false }, val onTwoFingerTap: (() -> Unit)? = null)

private fun swipeDirection(d: Offset, elapsed: Long, minPx: Float): Swipe? {
    if (elapsed > SWIPE_MAX_MS) return null
    val ax = kotlin.math.abs(d.x)
    val ay = kotlin.math.abs(d.y)
    return when {
        ax >= minPx && ax > 2 * ay -> if (d.x > 0) Swipe.RIGHT else Swipe.LEFT
        ay >= minPx && ay > 2 * ax -> if (d.y > 0) Swipe.DOWN else Swipe.UP
        else -> null
    }
}
