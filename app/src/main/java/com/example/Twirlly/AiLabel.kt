package com.example.twirlly

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore

/** "AI-generated" labels. The creator can add the label to their own post, and the Twirlly team can add it too. */
object AiLabel {
    suspend fun isAi(cloudId: String): Boolean = PostMeta.get(cloudId).ai

    fun set(cloudId: String, on: Boolean) {
        try {
            FirebaseFirestore.getInstance().collection("posts").document(cloudId).update(mapOf("ai" to on, "aiBy" to "creator"))
            PostMeta.refresh(cloudId)
        } catch (_: Exception) {}
    }
}

@Composable
fun AiTag(modifier: Modifier = Modifier) {
    Text(
        "✨ AI-generated", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0xCC7B2FF7)).padding(horizontal = 9.dp, vertical = 3.dp)
    )
}
