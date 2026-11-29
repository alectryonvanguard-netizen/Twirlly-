package com.example.twirlly

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** "Clear display": hides likes, buttons and captions while you watch. Scrolling to the next video brings them back. */
object ClearDisplay {
    var on by mutableStateOf(false)
}

/** Add this to anything that should disappear in clear display (rail, caption, top tabs). */
fun Modifier.hideWhenClear(): Modifier =
    this.graphicsLayer { alpha = if (ClearDisplay.on) 0f else 1f }
