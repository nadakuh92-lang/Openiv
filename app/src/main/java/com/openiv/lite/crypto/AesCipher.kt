package com.openiv.lite.crypto

import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object AesCipher {

    fun decryptAesEcb(data: ByteArray, key: ByteArray, rounds: Int = 16): ByteArray {
        require(key.size == 16 || key.size == 24 || key.size == 32) {
            "Kunci AES harus 16, 24, atau 32 byte (saat ini ${key.size} byte)."
        }
        val out = data.copyOf()
        val alignedLen = (out.size / 16) * 16
        if (alignedLen == 0) return out

        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))

        val work = out.copyOfRange(0, alignedLen)
        repeat(rounds.coerceAtLeast(1)) {
            val dec = cipher.doFinal(work)
            System.arraycopy(dec, 0, work, 0, alignedLen)
        }
        System.arraycopy(work, 0, out, 0, alignedLen)
        return out
    }

    fun encryptAesEcb(data: ByteArray, key: ByteArray, rounds: Int = 16): ByteArray {
        require(key.size == 16 || key.size == 24 || key.size == 32) {
            "Kunci AES harus 16, 24, atau 32 byte."
        }
        val out = data.copyOf()
        val alignedLen = (out.size / 16) * 16
        if (alignedLen == 0) return out

        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))

        val work = out.copyOfRange(0, alignedLen)
        repeat(rounds.coerceAtLeast(1)) {
            val enc = cipher.doFinal(work)
            System.arraycopy(enc, 0, work, 0, alignedLen)
        }
        System.arraycopy(work, 0, out, 0, alignedLen)
        return out
    }

    fun decryptSingleEcb(data: ByteArray, key: ByteArray): ByteArray =
        decryptAesEcb(data, key, rounds = 1)

    fun sha1(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-1").digest(data)

    fun sha1Hex(data: ByteArray): String =
        sha1(data).joinToString("") { "%02x".format(it) }

    fun toHex(data: ByteArray): String =
        data.joinToString("") { "%02x".format(it) }

    fun parseKeyInput(input: String): ByteArray? {
        val cleaned = input.trim()
            .removePrefix("0x")
            .removePrefix("0X")
            .replace(Regex("[\\s,:-]+"), "")
        if (cleaned.length == 64 && cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return ByteArray(32) { idx ->
                cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }
        if (cleaned.length == 32 && cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return ByteArray(16) { idx ->
                cleaned.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }
        return try {
            val decoded = Base64.decode(input.trim(), Base64.DEFAULT)
            if (decoded.size == 32 || decoded.size == 16) decoded else null
        } catch (_: Exception) {
            null
        }
    }
}
