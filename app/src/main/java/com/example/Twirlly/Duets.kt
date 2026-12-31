package com.example.twirlly

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/**
 * The original video of a duet. It plays silently next to (or on top of) the duet video, so the sound you hear is the duet's.
 * The layout "side" shows both halves of the screen, "pip" shows the original in a small window.
 */
@Composable
fun DuetOriginal(o: Video, playing: Boolean) {
    val proj = o.project
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            proj != null -> ProjectPlayer(proj, o.id, playing, true) { }
            o.isImage -> AsyncImage(model = mediaModel(o.images.firstOrNull() ?: o.url), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> PlayerLayer(o, playing, true) { }
        }
        Text("@" + o.user, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
    }
}
