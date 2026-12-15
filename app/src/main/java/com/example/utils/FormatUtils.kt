package com.example.utils

import java.security.SecureRandom
import java.util.Locale
import kotlin.math.roundToLong

object FormatUtils {
    private val random = SecureRandom()

    fun generateSixDigitCode(): String {
        val number = random.nextInt(1_000_000)
        return String.format(Locale.US, "%06d", number)
    }

    fun buildQrPayload(roomCode: String): String = "totoswitch://pair?code=$roomCode"

    fun extractSixDigitCode(raw: String): String? {
        val trimmed = raw.trim()
        if (Regex("^[0-9]{6}$").matches(trimmed)) return trimmed
        val match = Regex("code=([0-9]{6})").find(trimmed)
        if (match != null) return match.groupValues[1]
        val anySix = Regex("\\b([0-9]{6})\\b").find(trimmed)
        return anySix?.groupValues?.get(1)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatMb(bytes: Long): String {
        val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.2f MB", mb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0.00 MB/s"
        val mbPerSec = bytesPerSec / (1024.0 * 1024.0)
        return if (mbPerSec >= 0.1) {
            String.format(Locale.US, "%.2f MB/s", mbPerSec)
        } else {
            val kbPerSec = bytesPerSec / 1024.0
            String.format(Locale.US, "%.0f KB/s", kbPerSec)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds <= 0L) return "Calculando..."
        val mins = seconds / 60L
        val secs = seconds % 60L
        return when {
            mins >= 60 -> {
                val hrs = mins / 60L
                val remMins = mins % 60L
                "${hrs}h ${remMins}m"
            }
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s restantes"
        }
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9._\\- ()]"), "_").trim()
        return cleaned.ifBlank { "archivo_${System.currentTimeMillis()}" }.take(180)
    }

    fun estimateEtaSeconds(remainingBytes: Long, bytesPerSec: Long): Long {
        if (remainingBytes <= 0L || bytesPerSec <= 0L) return 0L
        return (remainingBytes.toDouble() / bytesPerSec.toDouble()).roundToLong().coerceAtLeast(1L)
    }
}
