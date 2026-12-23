package com.example.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Reusable Modifier for multi-language physical USB/Bluetooth keyboards on Jetpack Compose text fields.
 *
 * - Only handles Key.Tab (Next / Shift+Tab Previous), single-line Key.Enter / Key.NumPadEnter,
 *   and Key.Escape (clear focus or [onEscapeAction]).
 * - Never intercepts or consumes language-switching shortcuts (Alt+Shift, Ctrl+Space, Shift+Space,
 *   Meta+Space, Key.LanguageSwitch, KEYCODE_SWITCH_CHARSET) or any Ctrl/Alt/Meta combination.
 * - Ignores canceled events or events while IME composition is active so Arabic/diacritics/predictive
 *   typing works cleanly across all device layouts.
 */
@Composable
fun Modifier.hardwareKeyboardSupport(
    onEnterAction: (() -> Unit)? = null,
    moveToNextOnTab: Boolean = true,
    singleLine: Boolean = true,
    isComposing: Boolean = false,
    onEscapeAction: (() -> Unit)? = null
): Modifier {
    val focusManager = LocalFocusManager.current
    return this.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (event.nativeKeyEvent.isCanceled || isComposing) return@onPreviewKeyEvent false

        val nativeKeyCode = event.nativeKeyEvent.keyCode
        if (
            event.key == Key.LanguageSwitch ||
            nativeKeyCode == AndroidKeyEvent.KEYCODE_LANGUAGE_SWITCH ||
            nativeKeyCode == AndroidKeyEvent.KEYCODE_SWITCH_CHARSET ||
            event.isCtrlPressed ||
            event.isAltPressed ||
            event.isMetaPressed ||
            (event.key == Key.Spacebar && event.isShiftPressed)
        ) {
            return@onPreviewKeyEvent false
        }

        when (event.key) {
            Key.Tab -> {
                if (moveToNextOnTab) {
                    val direction = if (event.isShiftPressed) {
                        FocusDirection.Previous
                    } else {
                        FocusDirection.Next
                    }
                    focusManager.moveFocus(direction)
                    true
                } else {
                    false
                }
            }

            Key.Enter, Key.NumPadEnter -> {
                if (singleLine && !event.isShiftPressed) {
                    if (onEnterAction != null) {
                        onEnterAction()
                    } else {
                        focusManager.moveFocus(FocusDirection.Next)
                    }
                    true
                } else {
                    false
                }
            }

            Key.Escape -> {
                if (onEscapeAction != null) {
                    onEscapeAction()
                } else {
                    focusManager.clearFocus()
                }
                true
            }

            else -> false
        }
    }
}

/**
 * Sheet/dialog-level physical keyboard shortcuts (e.g. Escape to dismiss, Ctrl/Cmd+S to save).
 * Never consumes language-switching shortcuts or Alt combinations.
 */
fun Modifier.externalKeyboardSheetShortcuts(
    onEscape: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null
): Modifier = this.onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown || event.nativeKeyEvent.isCanceled) {
        return@onPreviewKeyEvent false
    }
    val nativeKeyCode = event.nativeKeyEvent.keyCode
    if (
        event.isAltPressed ||
        event.key == Key.LanguageSwitch ||
        event.key == Key.Spacebar ||
        nativeKeyCode == AndroidKeyEvent.KEYCODE_LANGUAGE_SWITCH ||
        nativeKeyCode == AndroidKeyEvent.KEYCODE_SWITCH_CHARSET
    ) {
        return@onPreviewKeyEvent false
    }
    when {
        event.key == Key.Escape &&
            !event.isCtrlPressed &&
            !event.isMetaPressed &&
            onEscape != null -> {
            onEscape()
            true
        }

        (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.S && onSave != null -> {
            onSave()
            true
        }

        else -> false
    }
}

/**
 * Returns a [MutableInteractionSource] that explicitly requests focus on [focusRequester]
 * whenever the field is pressed, ensuring physical keystrokes are captured inside ModalBottomSheets
 * without consuming cursor-placement or text-selection gestures.
 */
@Composable
fun rememberRequestFocusInteractionSource(focusRequester: FocusRequester): MutableInteractionSource {
    val interactionSource = remember(focusRequester) { MutableInteractionSource() }
    LaunchedEffect(interactionSource, focusRequester) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                runCatching { focusRequester.requestFocus() }
            }
        }
    }
    return interactionSource
}
