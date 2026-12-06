package com.example.twirlly

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/** Colours of a chat. With a photo behind the chat, they are taken from the photo. */
class ChatColors(val mine: Brush, val mineText: Color, val other: Color, val text: Color, val sub: Color, val scrim: Color, val input: Color) {
    companion object {
        fun default(text: Color) = ChatColors(
            Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7))), Color.White, Color(0x33888888), text, Color.Gray, Color.Transparent, Color.Transparent
        )
    }
}

/** Picks bubble colours, text colours and a readable layer from the photo. */
fun chatColorsFrom(bmp: Bitmap): ChatColors {
    val p = Palette.from(bmp).maximumColorCount(16).generate()
    val light = (p.dominantSwatch?.hsl?.get(2) ?: 0.3f) > 0.62f
    val a = p.getVibrantColor(p.getMutedColor(0xFFFF2D87.toInt()))
    val b = p.getDarkVibrantColor(p.getDarkMutedColor(0xFF7B2FF7.toInt()))
    val mineText = if (ColorUtils.calculateLuminance(a) > 0.55 && ColorUtils.calculateLuminance(b) > 0.45) Color.Black else Color.White
    val mine = Brush.horizontalGradient(listOf(Color(a), Color(b)))
    return if (light) ChatColors(mine, mineText, Color(0xD9FFFFFF), Color(0xFF101018), Color(0xFF30303C), Color(0x33FFFFFF), Color(0xD9FFFFFF))
    else ChatColors(mine, mineText, Color(0x99000000), Color.White, Color(0xFFD8D8E4), Color(0x66000000), Color(0x99000000))
}

/** A photo behind a chat. It is kept on your phone, and can also be shared so your friend sees it too. */
object ChatTheme {
    private fun dir(ctx: Context) = File(ctx.filesDir, "chat_themes").apply { mkdirs() }
    private fun mine(ctx: Context, id: String) = File(dir(ctx), "$id.jpg")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_chat_theme", Context.MODE_PRIVATE)
    private fun off(ctx: Context, id: String) = prefs(ctx).getBoolean("off_$id", false)

    /** Your own photo if you chose one, otherwise the one your friend shared. */
    suspend fun picture(ctx: Context, chatId: String, sharedUrl: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (off(ctx, chatId)) return@withContext null
        val f = mine(ctx, chatId)
        if (f.exists()) return@withContext BitmapFactory.decodeFile(f.absolutePath)
        if (sharedUrl == null) return@withContext null
        val c = File(dir(ctx), "$chatId.shared.jpg")
        val key = File(dir(ctx), "$chatId.key")
        try {
            if (!(c.exists() && key.exists() && key.readText() == sharedUrl.hashCode().toString())) {
                URL(sharedUrl).openStream().use { i -> c.outputStream().use { o -> i.copyTo(o) } }
                key.writeText(sharedUrl.hashCode().toString())
            }
            BitmapFactory.decodeFile(c.absolutePath)
        } catch (e: Exception) { null }
    }

    /** Saves the photo on this phone (shrunk to 1080 px). With share = true it is also sent to the chat. Returns false if sharing failed. */
    suspend fun set(ctx: Context, chatId: String, uri: Uri, share: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (o.outWidth / (s * 2) >= 1080 && o.outHeight / (s * 2) >= 1080) s *= 2
            val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return@withContext false
            val f = mine(ctx, chatId)
            f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            prefs(ctx).edit().remove("off_$chatId").apply()
            if (!share) return@withContext true
            val uid = Cloud.uid() ?: return@withContext false
            val ref = FirebaseStorage.getInstance().reference.child("users/$uid/chat/theme_" + chatId + "_" + System.currentTimeMillis() + ".jpg")
            ref.putFile(Uri.fromFile(f), StorageMetadata.Builder().setContentType("image/jpeg").build()).await()
            val url = ref.downloadUrl.await().toString()
            FirebaseFirestore.getInstance().collection("chats").document(chatId).update("theme", mapOf("url" to url, "by" to uid)).await()
            true
        } catch (e: Exception) { false }
    }

    /** Removes the picture on this phone, and hides the one your friend shared. */
    fun hide(ctx: Context, chatId: String) {
        mine(ctx, chatId).delete(); File(dir(ctx), "$chatId.shared.jpg").delete()
        prefs(ctx).edit().putBoolean("off_$chatId", true).apply()
    }

    /** Removes the shared picture for both of you. */
    suspend fun removeShared(chatId: String) {
        try { FirebaseFirestore.getInstance().collection("chats").document(chatId).update("theme", FieldValue.delete()).await() } catch (_: Exception) {}
    }
}
