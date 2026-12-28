package com.zerofg.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.FilledTonalButton as M3FilledTonalButton
import androidx.compose.material3.IconButton as M3IconButton
import androidx.compose.material3.OutlinedButton as M3OutlinedButton
import androidx.compose.material3.TextButton as M3TextButton

/** Shrinks a little while pressed. Only watches touches, so clicks and scrolling still work. */
fun Modifier.pressBounce(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pressed = true
            waitForUpOrCancellation()
            pressed = false
        }
    }
}

// Same names as the Material 3 buttons, so every button in this package gets the press animation.
@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    M3Button(onClick = onClick, modifier = modifier.pressBounce(), enabled = enabled, content = content)

@Composable
fun FilledTonalButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    M3FilledTonalButton(onClick = onClick, modifier = modifier.pressBounce(), enabled = enabled, content = content)

@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    M3OutlinedButton(onClick = onClick, modifier = modifier.pressBounce(), enabled = enabled, content = content)

@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    M3TextButton(onClick = onClick, modifier = modifier.pressBounce(), enabled = enabled, content = content)

@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    M3IconButton(onClick = onClick, modifier = modifier.pressBounce(), enabled = enabled, content = content)

/**
 * A full-width dialog that animates in and out. Call `close` to dismiss it with the animation;
 * [onClose] runs after the animation. [onBack] handles Back and outside taps.
 */
@Composable
fun PanelDialog(
    onClose: () -> Unit,
    onBack: (close: () -> Unit) -> Unit = { it() },
    /** Slide in from the right like a sub-page, and leave to the right. */
    sideways: Boolean = false,
    content: @Composable (close: () -> Unit) -> Unit
) {
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val close: () -> Unit = { shown.targetState = false }
    LaunchedEffect(shown.currentState, shown.targetState) {
        if (!shown.currentState && !shown.targetState) onClose()
    }
    Dialog(onDismissRequest = { onBack(close) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Turn off the system's own dialog animation so it does not mix with the slide.
        if (sideways) (LocalView.current.parent as? DialogWindowProvider)?.window?.setWindowAnimations(0)
        AnimatedVisibility(
            shown,
            enter = if (sideways) slideInHorizontally(tween(280)) { it }
                else fadeIn() + scaleIn(initialScale = 0.94f) + slideInVertically { it / 8 },
            exit = if (sideways) slideOutHorizontally(tween(240)) { it }
                else fadeOut() + scaleOut(targetScale = 0.94f) + slideOutVertically { it / 8 }
        ) { content(close) }
    }
}
