package com.localvault.app.security

import com.localvault.app.data.Credential
import com.localvault.app.security.BackupJsonCodec.optInt
import com.localvault.app.security.BackupJsonCodec.optLong
import com.localvault.app.security.BackupJsonCodec.optString
import com.localvault.app.security.BackupJsonCodec.requireObjectList
import java.nio.charset.StandardCharsets

/**
 * ローカル暗号化バックアップ（.lvault 形式）のエクスポート・インポート。
 * - v2 (現行): パスフレーズから Argon2id (デフォルト 19 MiB / 2回 / 並列1) で鍵を導出し、AES-256-GCM で暗号化。
 * - v1 (後方互換): PBKDF2-HMAC-SHA256 形式の旧バックアップのインポートにも対応。
 */
object BackupCryptoManager {
    private const val FORMAT_MAGIC = "LOCALVAULT_BACKUP"
    private const val FORMAT_VERSION_V1_PBKDF2 = 1
    private const val FORMAT_VERSION_V2_ARGON2ID = 2
    private const val CURRENT_FORMAT_VERSION = FORMAT_VERSION_V2_ARGON2ID

    private const val MIN_PBKDF2_ITERATIONS = 1_000L
    private const val MAX_PBKDF2_ITERATIONS = 5_000_000L

    private const val MIN_ARGON2_MEMORY_KIB = 1_024L // 1 MiB
    private const val MAX_ARGON2_MEMORY_KIB = 131_072L // 128 MiB（OOM DoS 防止）
    private const val MIN_ARGON2_ITERATIONS = 1L
    private const val MAX_ARGON2_ITERATIONS = 20L
    private const val MIN_ARGON2_PARALLELISM = 1L
    private const val MAX_ARGON2_PARALLELISM = 8L

    private const val MAX_BACKUP_JSON_LENGTH = 50 * 1024 * 1024 // 50MB 上限（OOM DoS防止）

    fun exportEncryptedBackup(
        credentials: List<Credential>,
        passphrase: CharArray,
        argon2Params: CryptoManager.Argon2Params = CryptoManager.Argon2Params()
    ): String {
        require(passphrase.isNotEmpty()) { "パスフレーズが空です" }
        require(argon2Params.memoryKiB.toLong() in MIN_ARGON2_MEMORY_KIB..MAX_ARGON2_MEMORY_KIB) {
            "不正なメモリコストです"
        }
        require(argon2Params.iterations.toLong() in MIN_ARGON2_ITERATIONS..MAX_ARGON2_ITERATIONS) {
            "不正な反復回数です"
        }
        require(argon2Params.parallelism.toLong() in MIN_ARGON2_PARALLELISM..MAX_ARGON2_PARALLELISM) {
            "不正な並列度です"
        }
        require(argon2Params.memoryKiB >= 8 * argon2Params.parallelism) {
            "メモリコストが並列度に対して不足しています"
        }

        val itemsList = credentials.map { cred ->
            linkedMapOf<String, Any?>(
                "title" to cred.title,
                "url" to cred.url,
                "domain" to cred.domain,
                "packageName" to cred.packageName,
                "username" to cred.username,
                "password" to cred.password,
                "notes" to cred.notes,
                "createdAt" to cred.createdAt,
                "updatedAt" to cred.updatedAt
            )
        }

        val innerJson = BackupJsonCodec.encodeObject(
            linkedMapOf(
                "version" to CURRENT_FORMAT_VERSION,
                "exportedAt" to System.currentTimeMillis(),
                "items" to itemsList
            ),
            indentSpaces = 0
        )

        val salt = CryptoManager.generateSalt()
        val key = CryptoManager.deriveKeyWithArgon2id(
            password = passphrase,
            salt = salt,
            memoryKiB = argon2Params.memoryKiB,
            iterations = argon2Params.iterations,
            parallelism = argon2Params.parallelism
        )
        val plaintextBytes = innerJson.toByteArray(StandardCharsets.UTF_8)
        return try {
            val aad = buildV2Aad(
                memoryKiB = argon2Params.memoryKiB,
                iterations = argon2Params.iterations,
                parallelism = argon2Params.parallelism
            )
            val encrypted = CryptoManager.encryptAesGcm(
                plaintext = plaintextBytes,
                key = key,
                aad = aad
            )
            BackupJsonCodec.encodeObject(
                linkedMapOf(
                    "magic" to FORMAT_MAGIC,
                    "version" to CURRENT_FORMAT_VERSION,
                    "kdf" to CryptoManager.KdfAlgorithm.ARGON2ID.id,
                    "memoryKiB" to argon2Params.memoryKiB,
                    "iterations" to argon2Params.iterations,
                    "parallelism" to argon2Params.parallelism,
                    "salt" to CryptoManager.toBase64(salt),
                    "iv" to CryptoManager.toBase64(encrypted.iv),
                    "ciphertext" to CryptoManager.toBase64(encrypted.ciphertext)
                ),
                indentSpaces = 2
            )
        } finally {
            CryptoManager.zeroize(plaintextBytes)
            CryptoManager.zeroize(key)
        }
    }

    fun importEncryptedBackup(
        encryptedJson: String,
        passphrase: CharArray
    ): List<Credential> {
        require(encryptedJson.length <= MAX_BACKUP_JSON_LENGTH) {
            "バックアップファイルが大きすぎます"
        }
        val outer = BackupJsonCodec.parseObject(encryptedJson)
        require(outer.optString("magic") == FORMAT_MAGIC) {
            "無効なバックアップファイル形式です"
        }
        val version = outer.optInt("version", -1)
        require(version == FORMAT_VERSION_V1_PBKDF2 || version == FORMAT_VERSION_V2_ARGON2ID) {
            "未対応のバックアップバージョンです: $version"
        }
        require(passphrase.isNotEmpty()) {
            "パスフレーズが空です"
        }

        val saltB64 = outer.optString("salt", "")
        val ivB64 = outer.optString("iv", "")
        val ctB64 = outer.optString("ciphertext", "")
        require(saltB64.isNotBlank() && ivB64.isNotBlank() && ctB64.isNotBlank()) {
            "バックアップの暗号データが欠損しています"
        }
        val salt = CryptoManager.fromBase64(saltB64)
        val iv = CryptoManager.fromBase64(ivB64)
        val ciphertext = CryptoManager.fromBase64(ctB64)
        require(salt.size in 16..64) { "不正なソルト長です" }
        require(iv.size == CryptoManager.GCM_IV_SIZE_BYTES) { "不正なIV長です" }
        require(ciphertext.size > 16) { "暗号文が破損しています" }

        val key: ByteArray
        val aad: ByteArray
        when (version) {
            FORMAT_VERSION_V1_PBKDF2 -> {
                val kdf = outer.optString("kdf", "")
                if (kdf.isNotBlank()) {
                    require(kdf == CryptoManager.KdfAlgorithm.PBKDF2_HMAC_SHA256.id) {
                        "未対応のKDFアルゴリズムです"
                    }
                }
                val iterationsLong = outer.optLong("iterations", -1L)
                require(iterationsLong in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
                    "不正な反復回数です: $iterationsLong"
                }
                key = CryptoManager.deriveKeyFromPassword(passphrase, salt, iterationsLong.toInt())
                aad = "$FORMAT_MAGIC:$FORMAT_VERSION_V1_PBKDF2".toByteArray(StandardCharsets.UTF_8)
            }
            FORMAT_VERSION_V2_ARGON2ID -> {
                val kdf = outer.optString("kdf", "")
                require(kdf == CryptoManager.KdfAlgorithm.ARGON2ID.id) {
                    "未対応のKDFアルゴリズムです"
                }
                val memoryKiBLong = outer.optLong("memoryKiB", -1L)
                val iterationsLong = outer.optLong("iterations", -1L)
                val parallelismLong = outer.optLong("parallelism", -1L)
                require(memoryKiBLong in MIN_ARGON2_MEMORY_KIB..MAX_ARGON2_MEMORY_KIB) {
                    "不正なメモリコストです: $memoryKiBLong"
                }
                require(iterationsLong in MIN_ARGON2_ITERATIONS..MAX_ARGON2_ITERATIONS) {
                    "不正な反復回数です: $iterationsLong"
                }
                require(parallelismLong in MIN_ARGON2_PARALLELISM..MAX_ARGON2_PARALLELISM) {
                    "不正な並列度です: $parallelismLong"
                }
                val memoryKiB = memoryKiBLong.toInt()
                val iterations = iterationsLong.toInt()
                val parallelism = parallelismLong.toInt()
                require(memoryKiB >= 8 * parallelism) {
                    "メモリコストが並列度に対して不足しています"
                }
                key = CryptoManager.deriveKeyWithArgon2id(
                    password = passphrase,
                    salt = salt,
                    memoryKiB = memoryKiB,
                    iterations = iterations,
                    parallelism = parallelism
                )
                aad = buildV2Aad(memoryKiB, iterations, parallelism)
            }
            else -> throw IllegalArgumentException("未対応のバックアップバージョンです: $version")
        }

        val plainBytes = try {
            CryptoManager.decryptAesGcm(
                payload = CryptoManager.EncryptedPayload(iv = iv, ciphertext = ciphertext),
                key = key,
                aad = aad
            )
        } finally {
            CryptoManager.zeroize(key)
        }

        val innerJson = try {
            String(plainBytes, StandardCharsets.UTF_8)
        } finally {
            CryptoManager.zeroize(plainBytes)
        }

        val inner = BackupJsonCodec.parseObject(innerJson)
        val items = inner.requireObjectList("items")
        val now = System.currentTimeMillis()
        return items.map { obj ->
            Credential(
                id = 0L,
                title = obj.optString("title"),
                url = obj.optString("url"),
                domain = obj.optString("domain"),
                packageName = obj.optString("packageName"),
                username = obj.optString("username"),
                password = obj.optString("password"),
                notes = obj.optString("notes"),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now)
            )
        }
    }

    private fun buildV2Aad(memoryKiB: Int, iterations: Int, parallelism: Int): ByteArray =
        "$FORMAT_MAGIC:$FORMAT_VERSION_V2_ARGON2ID:${CryptoManager.KdfAlgorithm.ARGON2ID.id}:$memoryKiB:$iterations:$parallelism"
            .toByteArray(StandardCharsets.UTF_8)
}
