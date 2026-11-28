package com.example.data

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object AuthCrypto {
  private const val ITERATIONS = 10_000
  private const val KEY_LENGTH_BITS = 256
  private const val SALT_BYTES = 16

  fun generateSalt(): String {
    val bytes = ByteArray(SALT_BYTES)
    SecureRandom().nextBytes(bytes)
    return Base64.getEncoder().encodeToString(bytes)
  }

  fun hashPassword(password: String, saltBase64: String): String {
    val salt = Base64.getDecoder().decode(saltBase64)
    val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
    val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
    val hash = factory.generateSecret(spec).encoded
    spec.clearPassword()
    return Base64.getEncoder().encodeToString(hash)
  }

  fun verifyPassword(password: String, saltBase64: String, expectedHashBase64: String): Boolean {
    val candidate = runCatching { hashPassword(password, saltBase64) }.getOrNull() ?: return false
    val candidateBytes = runCatching { Base64.getDecoder().decode(candidate) }.getOrNull() ?: return false
    val expectedBytes = runCatching { Base64.getDecoder().decode(expectedHashBase64) }.getOrNull() ?: return false
    return MessageDigest.isEqual(candidateBytes, expectedBytes)
  }
}
