package com.veto.app.model

import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap? = null,
    val isBlocked: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AppInfo) return false
        return packageName == other.packageName
    }

    override fun hashCode(): Int = packageName.hashCode()
}

data class LockConfig(
    val lockType: LockType = LockType.NONE,
    val pinHash: String = "",
    val pinSalt: String = "",
    val patternHash: String = "",
    val patternSalt: String = "",
    val recoveryCodeHash: String = "",
    val recoveryCodeSalt: String = "",
    val unlockDurationMinutes: Int = 1,
    val failedAttempts: Int = 0,
    val lockoutUntil: Long = 0,
    val isSetupComplete: Boolean = false
) {
    // Convenience property for backward compatibility
    val salt: String
        get() = pinSalt
}

enum class LockType {
    NONE,
    PIN,
    PATTERN
}

data class PatternPoint(val x: Int, val y: Int) {
    override fun toString(): String = "$x,$y"

    companion object {
        fun fromString(str: String): PatternPoint? {
            val parts = str.split(",")
            if (parts.size == 2) {
                return PatternPoint(parts[0].toIntOrNull() ?: 0, parts[1].toIntOrNull() ?: 0)
            }
            return null
        }
    }
}

typealias Pattern = List<PatternPoint>