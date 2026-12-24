package com.veto.app.model

import androidx.compose.ui.graphics.ImageBitmap

data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap? = null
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
    val unlockDurationMinutes: Int = UnlockDuration.ON_EXIT,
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
    // Faz parte do formato do hash salvo (SecurityUtils.hashPattern): não alterar
    override fun toString(): String = "$x,$y"

    companion object {
        const val MIN_PATTERN_SIZE = 4
    }
}
