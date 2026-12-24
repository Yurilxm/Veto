package com.veto.app

import com.veto.app.model.LockConfig
import com.veto.app.model.LockType
import com.veto.app.model.UnlockDuration
import com.veto.app.model.PatternPoint
import com.veto.app.util.SecurityUtils
import org.junit.Assert.*
import org.junit.Test

class LockConfigTest {

    @Test
    fun testDefaultLockConfig() {
        val config = LockConfig()
        assertEquals(LockType.NONE, config.lockType)
        assertEquals("", config.pinHash)
        assertEquals("", config.pinSalt)
        assertEquals("", config.patternHash)
        assertEquals("", config.patternSalt)
        assertEquals("", config.recoveryCodeHash)
        assertEquals("", config.recoveryCodeSalt)
        assertEquals(UnlockDuration.ON_EXIT, config.unlockDurationMinutes)
        assertEquals(0, config.failedAttempts)
        assertEquals(0L, config.lockoutUntil)
        assertFalse(config.isSetupComplete)
    }

    @Test
    fun testLockConfigWithPin() {
        val (pinHash, salt) = SecurityUtils.hashPin("1234")
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PIN,
            pinHash = pinHash,
            pinSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            isSetupComplete = true
        )

        assertEquals(LockType.PIN, config.lockType)
        assertEquals(pinHash, config.pinHash)
        assertEquals(salt, config.pinSalt)
        assertEquals(recoveryHash, config.recoveryCodeHash)
        assertEquals(recoverySalt, config.recoveryCodeSalt)
        assertTrue(config.isSetupComplete)
    }

    @Test
    fun testLockConfigWithPattern() {
        val pattern = listOf(
            PatternPoint(0, 0),
            PatternPoint(1, 1),
            PatternPoint(2, 2),
            PatternPoint(0, 2)
        )
        val (patternHash, salt) = SecurityUtils.hashPattern(pattern)
        val recoveryCode = SecurityUtils.generateRecoveryCode()
        val (recoveryHash, recoverySalt) = SecurityUtils.hashRecoveryCode(recoveryCode)

        val config = LockConfig(
            lockType = LockType.PATTERN,
            patternHash = patternHash,
            patternSalt = salt,
            recoveryCodeHash = recoveryHash,
            recoveryCodeSalt = recoverySalt,
            isSetupComplete = true
        )

        assertEquals(LockType.PATTERN, config.lockType)
        assertEquals(patternHash, config.patternHash)
        assertEquals(salt, config.patternSalt)
        assertEquals(recoveryHash, config.recoveryCodeHash)
        assertEquals(recoverySalt, config.recoveryCodeSalt)
        assertTrue(config.isSetupComplete)
    }

    @Test
    fun testFailedAttemptsIncrement() {
        var config = LockConfig()
        config = config.copy(failedAttempts = 1)
        assertEquals(1, config.failedAttempts)

        config = config.copy(failedAttempts = 5)
        assertEquals(5, config.failedAttempts)
    }

    @Test
    fun testLockoutUntil() {
        val futureTime = System.currentTimeMillis() + 60000
        val config = LockConfig(lockoutUntil = futureTime)
        assertEquals(futureTime, config.lockoutUntil)
        assertTrue(config.lockoutUntil > System.currentTimeMillis())
    }
}