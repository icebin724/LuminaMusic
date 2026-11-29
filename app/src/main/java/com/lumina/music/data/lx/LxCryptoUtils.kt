package com.lumina.music.data.lx

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM/Android-compatible crypto & compression helpers implementing the exact
 * `globalThis.lx.utils.crypto` / `buffer` / `zlib` specification from lx-music-mobile.
 */
object LxCryptoUtils {
    private val b64Encoder = Base64.getEncoder()
    private val b64Decoder = Base64.getMimeDecoder()

    fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun strToBase64(input: String): String =
        b64Encoder.encodeToString(input.toByteArray(StandardCharsets.UTF_8))

    fun bytesToBase64(bytes: ByteArray): String =
        b64Encoder.encodeToString(bytes)

    fun decodeBase64(b64: String): ByteArray {
        val cleaned = b64.trim()
        if (cleaned.isEmpty()) return ByteArray(0)
        return b64Decoder.decode(cleaned)
    }

    /**
     * Matches lx-music-mobile `utils.crypto.aesEncrypt(buffer, mode, key, iv)`.
     * Supports `aes-128-cbc` (PKCS5/7 padding), `aes-128-ecb` (PKCS5/7 padding, matching Java `Cipher.getInstance("AES")`),
     * and `aes-256-cbc`.
     */
    fun aesEncryptBase64(dataB64: String, mode: String, keyB64: String, ivB64: String): String {
        val data = decodeBase64(dataB64)
        val key = decodeBase64(keyB64)
        val iv = decodeBase64(ivB64)
        val normalizedMode = mode.lowercase().trim()
        val secretKey = SecretKeySpec(key, "AES")
        val cipher = when {
            normalizedMode.contains("ecb") -> {
                Cipher.getInstance("AES/ECB/PKCS5Padding").apply {
                    init(Cipher.ENCRYPT_MODE, secretKey)
                }
            }
            else -> {
                val fixedIv = ByteArray(16)
                System.arraycopy(iv, 0, fixedIv, 0, minOf(iv.size, 16))
                Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
                    init(Cipher.ENCRYPT_MODE, secretKey, IvParameterSpec(fixedIv))
                }
            }
        }
        return bytesToBase64(cipher.doFinal(data))
    }

    /**
     * Matches lx-music-mobile `utils.crypto.rsaEncrypt(buffer, key)` (`RSA/ECB/NoPadding`).
     */
    fun rsaEncryptBase64(dataB64: String, pemPublicKey: String): String {
        val data = decodeBase64(dataB64)
        val cleanKey = pemPublicKey
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace(Regex("""\s+"""), "")
        val keyBytes = decodeBase64(cleanKey)
        val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, pubKey)
        return bytesToBase64(cipher.doFinal(data))
    }

    fun zlibInflateBase64(dataB64: String): String {
        val input = decodeBase64(dataB64)
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                }
            }
            bytesToBase64(out.toByteArray())
        } finally {
            inflater.end()
        }
    }

    fun zlibDeflateBase64(dataB64: String): String {
        val input = decodeBase64(dataB64)
        val deflater = Deflater()
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                if (count == 0) break
                out.write(buf, 0, count)
            }
            bytesToBase64(out.toByteArray())
        } finally {
            deflater.end()
        }
    }
}
