package com.example.ui.components

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberIsImeVisible(): Boolean {
    val density = LocalDensity.current
    return WindowInsets.isImeVisible || WindowInsets.ime.getBottom(density) > 0
}

fun isImeCurrentlyOpen(view: View, reactiveImeVisible: Boolean): Boolean {
    if (reactiveImeVisible) return true
    return ViewCompat.getRootWindowInsets(view)
        ?.isVisible(WindowInsetsCompat.Type.ime()) == true
}

/**
 * Intercepts Back presses while the software keyboard is open on a live screen,
 * hiding the keyboard and clearing focus first instead of navigating away.
 */
@Composable
fun KeyboardDismissOnBackHandler(
    enabled: Boolean = true,
    onKeyboardDismissed: () -> Unit = {}
) {
    val isImeVisible = rememberIsImeVisible()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = enabled && isImeVisible) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        onKeyboardDismissed()
    }
}
