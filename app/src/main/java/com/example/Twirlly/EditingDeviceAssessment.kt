package com.example.twirlly

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecList
import android.os.Build
import android.os.PowerManager
import android.os.StatFs

enum class EditingModule(val label: String, val description: String) {
    ESSENTIAL("Essential", "Lightweight trimming and basic edits"),
    ENHANCED("Enhanced", "Effects, tracks and transitions"),
    PROFESSIONAL("Professional", "Keyframes, animations and advanced controls")
}

data class EditingDeviceAssessment(
    val totalRamMb: Long,
    val availableRamMb: Long,
    val cpuCores: Int,
    val glesVersion: Int,
    val freeStorageMb: Long,
    val hardwareDecoder: Boolean,
    val hardwareEncoder: Boolean,
    val thermalStatus: Int,
    val module: EditingModule
) {
    val performanceLimited: Boolean
        get() = thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE ||
            availableRamMb < 700 || freeStorageMb < 1500

    val shouldPausePlayback: Boolean
        get() = thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE || availableRamMb < 300

    val thermalLabel: String
        get() = when (thermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
            else -> "Unavailable"
        }
}

private val hardwareVideoCodecSupport: Pair<Boolean, Boolean> by lazy {
    val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
    fun supports(mime: String, encoder: Boolean) = codecs.any { codec ->
        codec.isEncoder == encoder &&
            codec.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
            if (Build.VERSION.SDK_INT >= 29) codec.isHardwareAccelerated else
                !codec.name.startsWith("OMX.google.", ignoreCase = true) &&
                    !codec.name.startsWith("c2.android.", ignoreCase = true) &&
                    !codec.name.startsWith("c2.google.", ignoreCase = true)
    }
    supports("video/avc", false) to supports("video/avc", true)
}

fun assessEditingDevice(context: Context): EditingDeviceAssessment {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memory = ActivityManager.MemoryInfo()
    activityManager?.getMemoryInfo(memory)
    val totalRamMb = memory.totalMem / (1024 * 1024)
    val availableRamMb = memory.availMem / (1024 * 1024)
    val glesVersion = activityManager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
    val freeStorageMb = StatFs(context.filesDir.absolutePath).availableBytes / (1024 * 1024)
    val thermalStatus = if (Build.VERSION.SDK_INT >= 29) {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus ?: -1
    } else {
        -1
    }
    val (hardwareDecoder, hardwareEncoder) = hardwareVideoCodecSupport
    val cores = Runtime.getRuntime().availableProcessors()

    val module = when {
        totalRamMb >= 8_000 && availableRamMb >= 1_500 && cores >= 8 &&
            glesVersion >= 0x30002 && freeStorageMb >= 8_000 &&
            hardwareDecoder && hardwareEncoder && thermalStatus in -1..PowerManager.THERMAL_STATUS_LIGHT ->
            EditingModule.PROFESSIONAL
        totalRamMb >= 4_000 && availableRamMb >= 700 && cores >= 4 &&
            glesVersion >= 0x30000 && freeStorageMb >= 1_500 &&
            hardwareDecoder && hardwareEncoder && thermalStatus in -1 until PowerManager.THERMAL_STATUS_MODERATE ->
            EditingModule.ENHANCED
        else -> EditingModule.ESSENTIAL
    }

    return EditingDeviceAssessment(
        totalRamMb = totalRamMb,
        availableRamMb = availableRamMb,
        cpuCores = cores,
        glesVersion = glesVersion,
        freeStorageMb = freeStorageMb,
        hardwareDecoder = hardwareDecoder,
        hardwareEncoder = hardwareEncoder,
        thermalStatus = thermalStatus,
        module = module
    )
}
