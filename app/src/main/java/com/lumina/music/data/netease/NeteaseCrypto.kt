package com.lumina.music.data.netease

import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin NetEase Cloud Music WEAPI & EAPI cryptography.
 * Enables direct client-side authentication, playlist sync, personalized recommendations,
 * and official high-quality audio URL resolution with zero external server dependency.
 */
object NeteaseCrypto {
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val EAPI_DELIMITER = "-36cd479b6b5-"
    private const val PUBLIC_KEY_BASE64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFb" +
            "t7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZ" +
            "MldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB"

    private val secureRandom = SecureRandom()

    private val rsaPublicKey: RSAPublicKey by lazy {
        val keyBytes = Base64.getDecoder().decode(PUBLIC_KEY_BASE64)
        val spec = X509EncodedKeySpec(keyBytes)
        KeyFactory.getInstance("RSA").generatePublic(spec) as RSAPublicKey
    }

    fun randomSecretKey(): String = buildString(16) {
        repeat(16) { append(BASE62[secureRandom.nextInt(BASE62.length)]) }
    }

    fun randomHex(bytesCount: Int = 16): String {
        val buf = ByteArray(bytesCount)
        secureRandom.nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun aesCbcBase64(text: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
            IvParameterSpec(IV.toByteArray(StandardCharsets.UTF_8)),
        )
        val encrypted = cipher.doFinal(text.toByteArray(StandardCharsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun aesEcbHexUpper(text: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
        )
        val encrypted = cipher.doFinal(text.toByteArray(StandardCharsets.UTF_8))
        return encrypted.joinToString("") { "%02X".format(it) }
    }

    /** Raw textbook RSA (no padding) matching NetEase's exact web/client algorithm. */
    private fun rsaNoPaddingHex(text: String): String {
        val pub = rsaPublicKey
        val msg = BigInteger(1, text.toByteArray(StandardCharsets.UTF_8))
        val res = msg.modPow(pub.publicExponent, pub.modulus)
        val keyLen = (pub.modulus.bitLength() + 7) / 8
        var bytes = res.toByteArray()
        if (bytes.size > keyLen) {
            bytes = bytes.copyOfRange(bytes.size - keyLen, bytes.size)
        } else if (bytes.size < keyLen) {
            val padded = ByteArray(keyLen)
            System.arraycopy(bytes, 0, padded, keyLen - bytes.size, bytes.size)
            bytes = padded
        }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun weApiEncrypt(jsonPayload: String): Map<String, String> {
        val secretKey = randomSecretKey()
        val enc1 = aesCbcBase64(jsonPayload, PRESET_KEY)
        val params = aesCbcBase64(enc1, secretKey)
        val encSecKey = rsaNoPaddingHex(secretKey.reversed())
        return mapOf(
            "params" to params,
            "encSecKey" to encSecKey,
        )
    }

    fun eApiEncrypt(apiPath: String, jsonPayload: String): Map<String, String> {
        val normalizedPath = if (apiPath.startsWith("/eapi")) {
            apiPath.replaceFirst("/eapi", "/api")
        } else if (apiPath.startsWith("/api")) {
            apiPath
        } else {
            "/api$apiPath"
        }
        val salt = "nobody${normalizedPath}use${jsonPayload}md5forencrypt"
        val digest = md5Hex(salt).lowercase(Locale.ROOT)
        val plain = "$normalizedPath$EAPI_DELIMITER$jsonPayload$EAPI_DELIMITER$digest"
        val cipherHex = aesEcbHexUpper(plain, EAPI_KEY)
        return mapOf("params" to cipherHex)
    }
}
