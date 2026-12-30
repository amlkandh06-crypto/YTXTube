package com.rawatube.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch










@Composable
fun CollapsingHeaderLayout(
    resetKey: Any? = null,
    header: @Composable () -> Unit,
    content: @Composable (top: Dp) -> Unit,
) {
    val density = LocalDensity.current
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    var headerPx by remember { mutableIntStateOf(0) }

    val offset = remember { Animatable(0f) }
    val settleSpec = spring<Float>(dampingRatio = 0.9f, stiffness = 420f)

    LaunchedEffect(resetKey) { if (reduced) offset.snapTo(0f) else offset.animateTo(0f, settleSpec) }

    // One collector for the whole scroll instead of a new coroutine per scroll delta: the
    // drag writes a conflated target, and the collector snaps the Animatable to the latest one.
    val dragTargets = remember {
        kotlinx.coroutines.flow.MutableSharedFlow<Float>(
            extraBufferCapacity = 1,
            onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
        )
    }
    LaunchedEffect(Unit) {
        dragTargets.collect { offset.snapTo(it) }
    }

    val connection = remember(reduced) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val h = headerPx.toFloat()
                if (h <= 0f || consumed.y == 0f) return Offset.Zero


                val target = (offset.value + consumed.y).coerceIn(-h, 0f)
                dragTargets.tryEmit(target)
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val h = headerPx.toFloat()
                val v = offset.value
                if (h > 0f && v < 0f && v > -h) {
                    val target = if (v < -h / 2f) -h else 0f
                    if (reduced) offset.snapTo(target) else offset.animateTo(target, settleSpec)
                }
                return Velocity.Zero
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The header's account button used to be glass over a layer of the header itself, so it
    // showed a blurred copy of what it was covering. It is a plain surface now.

    Box(Modifier.fillMaxSize().nestedScroll(connection)) {
        Box(Modifier.fillMaxSize()) {
            content(with(density) { headerPx.toDp() })
        }

        val page = c.surface
        val vignette = remember(page) { vignetteBrush(page, opaqueAtTop = true) }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height((statusTop + 72.dp) / 2)
                .graphicsLayer { alpha = if (headerPx > 0) (-offset.value / headerPx).coerceIn(0f, 1f) else 0f }
                .drawBehind { drawRect(vignette) },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { headerPx = it.height }
                .graphicsLayer {
                    translationY = offset.value

                    alpha = if (headerPx > 0) 1f - 0.5f * (-offset.value / headerPx).coerceIn(0f, 1f) else 1f
                }
                .background(c.surface),
        ) {
            header()
        }
    }
}


const val VignetteAlpha = 0.76f





fun vignetteBrush(color: Color, opaqueAtTop: Boolean): Brush {
    val stops = 12
    return Brush.verticalGradient(
        *Array(stops + 1) { i ->
            val t = i / stops.toFloat()
            val strength = if (opaqueAtTop) 1f - t else t
            t to color.copy(alpha = VignetteAlpha * strength * strength * (3f - 2f * strength))
        },
    )
}


/**
 * The same padding with a new top. It used to rebuild the values from top and bottom only,
 * which silently dropped the start and end padding - including the 92dp TV safe margin.
 */
@Composable
fun PaddingValues.withTop(top: Dp): PaddingValues {
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = top,
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding(),
    )
}
