package com.localvault.app.security

import com.localvault.app.data.Credential
import com.localvault.app.security.BackupJsonCodec.optInt
import com.localvault.app.security.BackupJsonCodec.optLong
import com.localvault.app.security.BackupJsonCodec.optString
import com.localvault.app.security.BackupJsonCodec.requireObjectList
import java.nio.charset.StandardCharsets

/**
 * ローカル暗号化バックアップ（.lvault 形式）のエクスポート・インポート。
 * パスフレーズから PBKDF2-HMAC-SHA256 (600,000回) で鍵を導出し、AES-256-GCM で全体を暗号化する。
 */
object BackupCryptoManager {
    private const val FORMAT_MAGIC = "LOCALVAULT_BACKUP"
    private const val FORMAT_VERSION = 1
    private const val MIN_ITERATIONS = 1_000
    private const val MAX_ITERATIONS = 5_000_000
    private const val MAX_BACKUP_JSON_LENGTH = 50 * 1024 * 1024 // 50MB 上限（OOM DoS防止）

    fun exportEncryptedBackup(
        credentials: List<Credential>,
        passphrase: CharArray,
        iterations: Int = CryptoManager.DEFAULT_PBKDF2_ITERATIONS
    ): String {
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
                "version" to FORMAT_VERSION,
                "exportedAt" to System.currentTimeMillis(),
                "items" to itemsList
            ),
            indentSpaces = 0
        )

        val salt = CryptoManager.generateSalt()
        val key = CryptoManager.deriveKeyFromPassword(passphrase, salt, iterations)
        val plaintextBytes = innerJson.toByteArray(StandardCharsets.UTF_8)
        return try {
            val aad = "$FORMAT_MAGIC:$FORMAT_VERSION".toByteArray(StandardCharsets.UTF_8)
            val encrypted = CryptoManager.encryptAesGcm(
                plaintext = plaintextBytes,
                key = key,
                aad = aad
            )
            BackupJsonCodec.encodeObject(
                linkedMapOf(
                    "magic" to FORMAT_MAGIC,
                    "version" to FORMAT_VERSION,
                    "kdf" to "PBKDF2WithHmacSHA256",
                    "iterations" to iterations,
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
        require(version == FORMAT_VERSION) {
            "未対応のバックアップバージョンです: $version"
        }
        require(passphrase.isNotEmpty()) {
            "パスフレーズが空です"
        }
        val iterations = outer.optInt("iterations", -1)
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) {
            "不正な反復回数です: $iterations"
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

        val key = CryptoManager.deriveKeyFromPassword(passphrase, salt, iterations)
        val plainBytes = try {
            val aad = "$FORMAT_MAGIC:$version".toByteArray(StandardCharsets.UTF_8)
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
}
