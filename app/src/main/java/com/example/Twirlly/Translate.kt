package com.example.twirlly

import android.content.Context
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await
import java.util.Locale

/** The language you read in. Comments and messages are translated into it when you tap Translate. */
object AppLang {
    val LANGS = listOf(
        "en" to "English", "sw" to "Kiswahili", "fr" to "Français", "es" to "Español", "pt" to "Português", "ar" to "العربية",
        "hi" to "हिन्दी", "de" to "Deutsch", "it" to "Italiano", "ru" to "Русский", "tr" to "Türkçe", "id" to "Indonesia",
        "zh" to "中文", "ja" to "日本語", "ko" to "한국어"
    )
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("twirlly_lang", Context.MODE_PRIVATE)
    fun get(ctx: Context): String {
        val saved = prefs(ctx).getString("lang", null)
        if (saved != null) return saved
        val dev = Locale.getDefault().language
        return if (LANGS.any { it.first == dev }) dev else "en"
    }
    fun set(ctx: Context, code: String) { prefs(ctx).edit().putString("lang", code).apply() }
}

/**
 * Translates text on the phone (no server). The first time for a language it downloads a small language pack.
 * Returns null when the text is already in your language or cannot be translated.
 */
suspend fun translateText(ctx: Context, text: String, target: String): String? {
    return try {
        val src = LanguageIdentification.getClient().identifyLanguage(text).await()
        if (src == "und" || src == target) return null
        val from = TranslateLanguage.fromLanguageTag(src) ?: return null
        val to = TranslateLanguage.fromLanguageTag(target) ?: return null
        val tr = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        try {
            tr.downloadModelIfNeeded().await()
            tr.translate(text).await()
        } finally { tr.close() }
    } catch (e: Exception) { null }
}
