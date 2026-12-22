package com.example.ui.components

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
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Reusable Modifier for physical USB/Bluetooth keyboards on Jetpack Compose text fields.
 *
 * - Intercepts Key.Tab (KeyDown): moves focus to Previous if Shift is pressed, else Next.
 * - Intercepts Key.Enter / Key.NumPadEnter (KeyDown):
 *   - On single-line fields (default): calls [onEnterAction] or moves focus to Next.
 *   - On multi-line fields ([singleLine] = false): lets plain Enter insert a newline and triggers
 *     [onEnterAction] (or clears focus) on Ctrl/Cmd+Enter.
 * - Intercepts Key.Escape (KeyDown): invokes [onEscapeAction] or clears focus via LocalFocusManager.
 * - Leaves all printable Unicode characters (Arabic, English, digits, symbols) untouched.
 */
@Composable
fun Modifier.hardwareKeyboardSupport(
    onEnterAction: (() -> Unit)? = null,
    moveToNextOnTab: Boolean = true,
    singleLine: Boolean = true,
    onEscapeAction: (() -> Unit)? = null
): Modifier {
    val focusManager = LocalFocusManager.current
    return this.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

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
                val shouldHandle = if (singleLine) {
                    !event.isShiftPressed
                } else {
                    event.isCtrlPressed || event.isMetaPressed
                }
                if (shouldHandle) {
                    if (onEnterAction != null) {
                        onEnterAction()
                    } else if (singleLine) {
                        focusManager.moveFocus(FocusDirection.Next)
                    } else {
                        focusManager.clearFocus()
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
 */
fun Modifier.externalKeyboardSheetShortcuts(
    onEscape: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null
): Modifier = this.onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when {
        event.key == Key.Escape && onEscape != null -> {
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
