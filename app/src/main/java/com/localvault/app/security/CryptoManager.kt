package com.localvault.app.security

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * LocalVault の中核となる暗号化ユーティリティ。
 * - 鍵導出: Argon2id (デフォルト 19 MiB / 2回 / 並列1 / OWASP推奨) ＋ PBKDF2WithHmacSHA256 後方互換
 * - 暗号化: AES-256-GCM (96-bit ランダム IV + 128-bit 認証タグ)
 * - メモリ保護: 使用済み鍵バッファの明示的なゼロクリア
 */
object CryptoManager {
    const val DEFAULT_PBKDF2_ITERATIONS = 600_000
    const val DEFAULT_ARGON2_MEMORY_KIB = 19_456 // 19 MiB (OWASP 推奨)
    const val DEFAULT_ARGON2_ITERATIONS = 2
    const val DEFAULT_ARGON2_PARALLELISM = 1
    const val KEY_SIZE_BYTES = 32 // 256-bit
    const val SALT_SIZE_BYTES = 32 // 256-bit
    const val GCM_IV_SIZE_BYTES = 12 // 96-bit
    private const val GCM_TAG_LENGTH_BITS = 128

    enum class KdfAlgorithm(val id: String) {
        PBKDF2_HMAC_SHA256("PBKDF2WithHmacSHA256"),
        ARGON2ID("Argon2id");

        companion object {
            fun fromId(id: String?): KdfAlgorithm? = entries.firstOrNull { it.id == id }
        }
    }

    data class Argon2Params(
        val memoryKiB: Int = DEFAULT_ARGON2_MEMORY_KIB,
        val iterations: Int = DEFAULT_ARGON2_ITERATIONS,
        val parallelism: Int = DEFAULT_ARGON2_PARALLELISM
    )

    private val secureRandom = SecureRandom()

    data class EncryptedPayload(
        val iv: ByteArray,
        val ciphertext: ByteArray
    ) {
        fun encodeToString(): String {
            val ivB64 = Base64.getEncoder().encodeToString(iv)
            val ctB64 = Base64.getEncoder().encodeToString(ciphertext)
            return "$ivB64:$ctB64"
        }

        companion object {
            fun decodeFromString(encoded: String): EncryptedPayload {
                val parts = encoded.split(":")
                require(parts.size == 2) { "Invalid encrypted payload format" }
                return EncryptedPayload(
                    iv = Base64.getDecoder().decode(parts[0]),
                    ciphertext = Base64.getDecoder().decode(parts[1])
                )
            }
        }
    }

    fun generateRandomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        secureRandom.nextBytes(bytes)
        return bytes
    }

    fun generateDek(): ByteArray = generateRandomBytes(KEY_SIZE_BYTES)

    fun generateSalt(): ByteArray = generateRandomBytes(SALT_SIZE_BYTES)

    fun deriveKeyFromPassword(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_SIZE_BYTES * 8)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Argon2id (RFC 9106 / Version 1.3) でパスワードから鍵を導出する。
     * 呼び出し元の CharArray 自体は呼び出し側でゼロクリアする責務を維持する。
     */
    fun deriveKeyWithArgon2id(
        password: CharArray,
        salt: ByteArray,
        memoryKiB: Int = DEFAULT_ARGON2_MEMORY_KIB,
        iterations: Int = DEFAULT_ARGON2_ITERATIONS,
        parallelism: Int = DEFAULT_ARGON2_PARALLELISM,
        outputLengthBytes: Int = KEY_SIZE_BYTES,
        secret: ByteArray? = null,
        associatedData: ByteArray? = null
    ): ByteArray {
        require(salt.size >= 8) { "Argon2id salt must be at least 8 bytes" }
        require(parallelism in 1..16) { "Argon2id parallelism must be in 1..16" }
        require(memoryKiB >= 8 * parallelism) { "Argon2id memoryKiB must be at least 8 * parallelism" }
        require(iterations >= 1) { "Argon2id iterations must be at least 1" }
        require(outputLengthBytes in 4..1024) { "Argon2id outputLengthBytes must be in 4..1024" }

        val byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
        val passwordBytes = ByteArray(byteBuffer.remaining())
        byteBuffer.get(passwordBytes)
        return try {
            val builder = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withMemoryAsKB(memoryKiB)
                .withIterations(iterations)
                .withParallelism(parallelism)
            if (secret != null) {
                builder.withSecret(secret)
            }
            if (associatedData != null) {
                builder.withAdditional(associatedData)
            }
            val generator = Argon2BytesGenerator()
            generator.init(builder.build())
            val output = ByteArray(outputLengthBytes)
            generator.generateBytes(passwordBytes, output)
            output
        } finally {
            zeroize(passwordBytes)
            if (byteBuffer.hasArray()) {
                zeroize(byteBuffer.array())
            }
        }
    }

    fun encryptAesGcm(
        plaintext: ByteArray,
        key: ByteArray,
        aad: ByteArray? = null
    ): EncryptedPayload {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 requires a 32-byte key" }
        val iv = generateRandomBytes(GCM_IV_SIZE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(key, "AES")
        val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, gcmSpec)
        if (aad != null) {
            cipher.updateAAD(aad)
        }
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedPayload(iv = iv, ciphertext = ciphertext)
    }

    fun decryptAesGcm(
        payload: EncryptedPayload,
        key: ByteArray,
        aad: ByteArray? = null
    ): ByteArray {
        require(key.size == KEY_SIZE_BYTES) { "AES-256 requires a 32-byte key" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(key, "AES")
        val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, payload.iv)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, gcmSpec)
        if (aad != null) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(payload.ciphertext)
    }

    fun encryptString(plaintext: String, key: ByteArray): String {
        val payload = encryptAesGcm(plaintext.toByteArray(StandardCharsets.UTF_8), key)
        return payload.encodeToString()
    }

    fun decryptString(encoded: String, key: ByteArray): String {
        val payload = EncryptedPayload.decodeFromString(encoded)
        val decrypted = decryptAesGcm(payload, key)
        return try {
            String(decrypted, StandardCharsets.UTF_8)
        } finally {
            zeroize(decrypted)
        }
    }

    /**
     * 使いまわし検知などの比較用 SHA-256 ダイジェスト（保存はせずメモリ内のみで使用）
     */
    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun zeroize(bytes: ByteArray?) {
        bytes?.fill(0)
    }

    fun zeroize(chars: CharArray?) {
        chars?.fill('\u0000')
    }

    fun toBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun fromBase64(value: String): ByteArray = Base64.getDecoder().decode(value)
}
