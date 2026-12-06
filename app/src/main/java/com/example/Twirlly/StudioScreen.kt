package com.example.twirlly

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max

private val STUDIO_STICKER_PACKS: List<Pair<String, List<String>>> = listOf(
    "Smileys" to "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 😉 😍 🥰 😘 😋 😛 😜 🤪 😎 🤩 🥳 😏 😒 😞 😔 😢 😭 😤 😡 🤯 😱 😴 🤔 🫡 🥹 😬 🙄".split(" "),
    "Love" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💖 💗 💓 💞 💕 💘 💝 💌 😻 💋 🌹 🥀 💐 💍 💑 👩‍❤️‍👨 🫶".split(" "),
    "Party" to "🎉 🎊 🥳 🎂 🍰 🎈 🎁 🎀 🪩 🎵 🎶 🎤 🎧 🎸 🥁 🎺 🔥 ✨ 💫 ⭐ 🌟 💥 🏆 🥇 👑 💎".split(" "),
    "Nature" to "🌸 🌺 🌻 🌼 🌷 🌿 🍀 🌴 🌵 🌊 ⛰️ 🌈 ☀️ 🌙 ⭐ ☁️ ⚡ ❄️ 🔥 🌍 🦋 🐶 🐱 🦁 🐼 🦄 🐬 🦊".split(" "),
    "Food" to "🍕 🍔 🍟 🌮 🍣 🍜 🍝 🍩 🍪 🍫 🍦 🍓 🍉 🍍 🥑 🍌 ☕ 🧋 🍹 🍺 🥂 🍿".split(" "),
    "Pro" to "💯 🔝 🆒 🆕 🆓 ➡️ ⬆️ ✅ ❌ ⚠️ 🔔 📍 🎯 💡 🚀 🛸 🏁 📸 🎬 🎞️ 🧿 ♾️ ⚜️ 🔱 ✴️ ❇️".split(" "),
    "Gestures" to "👍 👎 👏 🙌 🙏 💪 🤝 ✌️ 🤞 🤟 🤘 👌 🤙 👋 🫰 ☝️ 👆 👇 👉 👈 ✋ 🖐️ 🫵 🤌".split(" ")
)
private val EMOJIS = ("😀 😂 🤣 😍 🥰 😎 🤩 🥳 😜 😭 😡 😱 🤔 😴 🥹 👍 👏 🙌 🙏 💪 🤝 🔥 💯 ✨ ⭐ 🌟 💥 🎉 🎶 🎵 " +
    "❤️ 💔 💖 🧡 💚 💙 💜 🌈 ☀️ 🌙 ⚡ 🌸 🍕 🍔 🍟 🍩 🎂 🎁 🐶 🐱 🦄 🐼 🚀 🏆 👑 💎 🎈 📸 💡").split(" ")

private val TEXT_COLORS = listOf(
    Color.White, Color.Black, Color(0xFFFFEB3B), Color(0xFFFF2D87),
    Color(0xFF00BCD4), Color(0xFF4CAF50), Color(0xFFFF80AB), Color(0xFFFF9800)
)
