package com.veto.app.util

import com.veto.app.model.PatternPoint
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object SecurityUtils {
    private const val HASH_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 100000
    private const val KEY_LENGTH = 256
    private const val SALT_LENGTH = 16
    private const val RECOVERY_CODE_LENGTH = 16
    private const val RECOVERY_CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val secureRandom = SecureRandom()

    fun generateSalt(): String {
        val salt = ByteArray(SALT_LENGTH)
        secureRandom.nextBytes(salt)
        return Base64.getEncoder().encodeToString(salt)
    }

    fun hashPin(pin: String): Pair<String, String> {
        val salt = generateSalt()
        val hash = hashData(pin, salt)
        return Pair(hash, salt)
    }

    fun hashPattern(pattern: List<PatternPoint>): Pair<String, String> {
        val salt = generateSalt()
        val patternString = pattern.joinToString(",") { it.toString() }
        val hash = hashData(patternString, salt)
        return Pair(hash, salt)
    }

    fun hashRecoveryCode(code: String): Pair<String, String> {
        val salt = generateSalt()
        val normalizedCode = normalizeRecoveryCodeInput(code)
        val hash = hashData(normalizedCode, salt)
        return Pair(hash, salt)
    }

    private fun hashData(data: String, salt: String): String {
        try {
            val saltBytes = Base64.getDecoder().decode(salt)
            val spec = PBEKeySpec(data.toCharArray(), saltBytes, ITERATIONS, KEY_LENGTH)
            val factory = SecretKeyFactory.getInstance(HASH_ALGORITHM)
            val hash = factory.generateSecret(spec).encoded
            return Base64.getEncoder().encodeToString(hash)
        } catch (e: Exception) {
            throw RuntimeException("Failed to hash data", e)
        }
    }

    // Sem credencial cadastrada (hash/salt vazios) a verificação falha em vez
    // de lançar RuntimeException — PBEKeySpec com salt vazio estourava e crashava o app.
    private fun isCredentialMissing(expectedHash: String, salt: String, input: String): Boolean =
        expectedHash.isBlank() || salt.isBlank() || input.isBlank()

    fun verifyPin(pin: String, expectedHash: String, salt: String): Boolean {
        if (isCredentialMissing(expectedHash, salt, pin)) return false
        val computedHash = hashData(pin, salt)
        return MessageDigest.isEqual(computedHash.toByteArray(StandardCharsets.UTF_8), expectedHash.toByteArray(StandardCharsets.UTF_8))
    }

    fun verifyPattern(pattern: List<PatternPoint>, expectedHash: String, salt: String): Boolean {
        if (pattern.isEmpty() || isCredentialMissing(expectedHash, salt, "pattern")) return false
        val patternString = pattern.joinToString(",") { it.toString() }
        val computedHash = hashData(patternString, salt)
        return MessageDigest.isEqual(computedHash.toByteArray(StandardCharsets.UTF_8), expectedHash.toByteArray(StandardCharsets.UTF_8))
    }

    fun verifyRecoveryCode(code: String, expectedHash: String, salt: String): Boolean {
        val normalizedCode = normalizeRecoveryCodeInput(code)
        if (isCredentialMissing(expectedHash, salt, normalizedCode)) return false
        val computedHash = hashData(normalizedCode, salt)
        return MessageDigest.isEqual(computedHash.toByteArray(StandardCharsets.UTF_8), expectedHash.toByteArray(StandardCharsets.UTF_8))
    }

    fun generateRecoveryCode(): String {
        val code = StringBuilder(RECOVERY_CODE_LENGTH)
        for (i in 0 until RECOVERY_CODE_LENGTH) {
            val randomIndex = secureRandom.nextInt(RECOVERY_CODE_CHARS.length)
            code.append(RECOVERY_CODE_CHARS[randomIndex])
            if (i % 4 == 3 && i != RECOVERY_CODE_LENGTH - 1) {
                code.append("-")
            }
        }
        return code.toString()
    }

    fun formatRecoveryCodeForDisplay(code: String): String {
        // Remove separators first, then chunk by 4 for display
        val normalized = normalizeRecoveryCodeInput(code)
        return normalized.chunked(4).joinToString(" ")
    }

    fun normalizeRecoveryCodeInput(input: String): String {
        return input.uppercase().replace("-", "").replace(" ", "")
    }
}