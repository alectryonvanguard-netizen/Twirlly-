package com.example.twirlly

import android.content.Context
import java.io.File

/** Built-in creators and posts so the app feels alive on a fresh install. */
object DemoContent {
    class Creator(
        val name: String,
        val display: String,
        val bio: String,
        val c1: String,
        val c2: String,
        val c3: String,
        val title: String,
        val emoji: String,
        val tag: String,
        val asset: String
    )

    val creators = listOf(
        Creator("luna.art", "Luna", "Digital artist. Colour is my language.", "#FF6A88", "#FF99AC", "#6A11CB", "LUNA ART", "🎨", "#art", "demo1.mp4"),
        Creator("neon.rider", "Neon Rider", "Night drives and city lights.", "#00C6FF", "#0072FF", "#1A0B2E", "NEON NIGHTS", "🏍️", "#neon", "demo2.mp4"),
        Creator("chef.maya", "Chef Maya", "Quick recipes in 30 seconds.", "#F7971E", "#FFD200", "#FF512F", "30 SECOND PASTA", "🍝", "#food", "demo3.mp4"),
        Creator("zed.plays", "Zed", "Gaming clips and fails.", "#11998E", "#38EF7D", "#0F2027", "BOSS DOWN", "🎮", "#gaming", "demo4.mp4"),
        Creator("noor.travels", "Noor", "Collecting sunsets around the world.", "#FF8008", "#FFC837", "#2C3E50", "GOLDEN HOUR", "🌅", "#travel", "demo5.mp4"),
        Creator("kai.fit", "Kai", "Daily workouts, no excuses.", "#E53935", "#FF6F00", "#212121", "NO EXCUSES", "💪", "#fitness", "demo6.mp4")
    )

    fun bioOf(name: String): String = creators.firstOrNull { it.name == name }?.bio ?: "Creator on Twirlly"
    fun displayOf(name: String): String = creators.firstOrNull { it.name == name }?.display ?: name

    private fun bundledVideo(ctx: Context, asset: String): String {
        val dir = File(ctx.cacheDir, "demo")
        if (!dir.exists() && !dir.mkdirs()) error("Could not create demo video cache")
        val file = File(dir, asset)
        if (!file.exists()) {
            ctx.assets.open(asset).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return file.absolutePath
    }

    fun build(ctx: Context): List<Video> {
        val rnd = java.util.Random(11)
        return creators.mapIndexed { i, c ->
            Video(
                id = (i + 1).toLong(),
                url = bundledVideo(ctx, c.asset),
                isImage = false,
                local = false,
                user = c.name,
                caption = c.title.lowercase().replaceFirstChar { it.uppercase() } + " " + c.emoji + " " + c.tag + " #twirlly",
                music = "Original sound - ${c.name}",
                likes = 800 + rnd.nextInt(9000),
                comments = listOf(Comment("sam", "This is so good!"), Comment("ava", "Love the colours " + c.emoji)),
                createdAt = System.currentTimeMillis() - (i + 1) * 3_600_000L
            )
        }
    }
}
