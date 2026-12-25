package io.github.shoalapps.squill

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester

/** Puts the cursor in a box as it appears, which brings the keyboard up too. */
@Composable
fun Modifier.focusWhenShown(): Modifier {
    val box = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { box.requestFocus() } }
    return focusRequester(box)
}
