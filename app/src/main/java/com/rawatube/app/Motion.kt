package com.rawatube.app

import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp


object Motion {
    val Emphasized = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)
    val Morph = CubicBezierEasing(0.35f, 0f, 0.15f, 1.12f)
    const val PageEnterMs = 220
    const val PageRiseMs = 280
    const val PageExitMs = 90

    const val MorphMs = 480

    const val CollapseMs = 380

    const val ControlsHideMs = 2_000L

    const val ScrubChromeMs = 220

    const val HoldSpeedMs = 580L
}


@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f) == 0f
    }
}

/**
 * [spec] collapsed to an instant snap when the system asks for animations to be removed.
 * Everything decorative goes through here, so the setting works everywhere without a
 * second code path: with animations on the spec is returned untouched.
 */
@Composable
fun <T> motion(spec: AnimationSpec<T>): AnimationSpec<T> =
    if (rememberReducedMotion()) snap() else spec

/** [motion] for the calls that only accept a finite spec, such as animateContentSize. */
@Composable
fun <T> motionFinite(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (rememberReducedMotion()) snap() else spec

/**
 * AnimatedVisibility that becomes an instant swap when the system asks for animations to be
 * removed. The default enter and exit are the same ones AnimatedVisibility uses, so nothing
 * looks different while animations are on.
 */
@Composable
fun MotionVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: EnterTransition = fadeIn() + expandIn(),
    exit: ExitTransition = fadeOut() + shrinkOut(),
    label: String = "AnimatedVisibility",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reduced) EnterTransition.None else enter,
        exit = if (reduced) ExitTransition.None else exit,
        label = label,
        content = content,
    )
}

/**
 * AnimatedContent that becomes an instant swap when the system asks for animations to be
 * removed. With no transitionSpec it calls AnimatedContent with its own default, so the
 * look while animations are on is unchanged.
 */
@Composable
fun <T> MotionContent(
    targetState: T,
    modifier: Modifier = Modifier,
    transitionSpec: (AnimatedContentTransitionScope<T>.() -> ContentTransform)? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    label: String = "AnimatedContent",
    content: @Composable AnimatedContentScope.(T) -> Unit,
) {
    val reduced = rememberReducedMotion()
    when {
        reduced -> AnimatedContent(
            targetState = targetState,
            modifier = modifier,
            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            contentAlignment = contentAlignment,
            label = label,
            content = content,
        )
        transitionSpec == null -> AnimatedContent(
            targetState = targetState,
            modifier = modifier,
            contentAlignment = contentAlignment,
            label = label,
            content = content,
        )
        else -> AnimatedContent(
            targetState = targetState,
            modifier = modifier,
            transitionSpec = transitionSpec,
            contentAlignment = contentAlignment,
            label = label,
            content = content,
        )
    }
}

/** Falls back to the theme accent, so the remote's focus ring follows the palette. */
internal val TvFocusColor: Color? = null

/**
 * Draws a focus ring around any surface and grows it slightly while focused, so a D-pad remote
 * can always tell where the selection is. Kept out of the touch path: it only reacts to focus.
 */
fun Modifier.tvFocusRing(
    radius: androidx.compose.ui.unit.Dp = Corners.Card,
    color: Color? = TvFocusColor,
): Modifier = composed {
    val ringColor = color ?: MaterialTheme.colorScheme.primary
    var focused by remember { mutableStateOf(false) }
    // The ring used to appear fully formed. It now grows in with the surface and carries a
    // soft halo, which is what makes the focused card readable from across the room.
    val glow by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = motion(tween(160, easing = Motion.Emphasized)),
        label = "tvFocusGlow",
    )
    onFocusChanged { focused = it.isFocused }
        .graphicsLayer {
            val grow = 1f + 0.06f * glow
            scaleX = grow
            scaleY = grow
        }
        .drawWithContent {
            drawContent()
            if (glow > 0f) {
                val stroke = 2.dp.toPx()
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.26f * glow),
                    topLeft = Offset(-stroke * 2f, -stroke * 2f),
                    size = Size(size.width + stroke * 4f, size.height + stroke * 4f),
                    cornerRadius = CornerRadius(radius.toPx() + stroke * 2f, radius.toPx() + stroke * 2f),
                    style = Stroke(stroke * 3f),
                )
                drawRoundRect(
                    color = ringColor.copy(alpha = glow),
                    topLeft = Offset(stroke / 2f, stroke / 2f),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(radius.toPx(), radius.toPx()),
                    style = Stroke(stroke),
                )
            }
        }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val tv = TvMode.isTv
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 1400f),
        label = "pressScale",
    )
    val layer = this.graphicsLayer { scaleX = scale; scaleY = scale }


    if (!enabled) return@composed layer
    layer
        .then(if (tv) Modifier.tvFocusRing() else Modifier)
        // One place that gives every tappable thing a role: without it TalkBack said
        // "double tap to activate" and never "button", on all 76 clickable sites.
        .semantics { role = Role.Button }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            // combinedClickable fires its own LongPress haptic after onLongClick returns, and the
            // two wrappers below fire one before it, so a long press buzzed twice. Its haptic is
            // off here and the two calls below are the single deliberate haptic per gesture.
            hapticFeedbackEnabled = false,
            onLongClick = onLongClick?.let { long -> { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); long() } },
            onClick = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() },
        )
}
