package com.sibvpn.app.vpn.ppp

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin RFC 2759 MS-CHAPv2 cryptography (MD4, DES ChallengeResponse, SHA-1 ChallengeHash)
 * for authenticating SSTP and L2TP PPP sessions directly against SibVPN RADIUS MS-CHAPv2.
 */
object MsChapV2Crypto {

    fun generateNTResponse(
        authenticatorChallenge: ByteArray,
        peerChallenge: ByteArray,
        username: String,
        password: String
    ): ByteArray {
        val challenge = challengeHash(peerChallenge, authenticatorChallenge, username)
        val passwordHash = ntPasswordHash(password)
        return challengeResponse(challenge, passwordHash)
    }

    fun challengeHash(peerChallenge: ByteArray, authChallenge: ByteArray, username: String): ByteArray {
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(peerChallenge, 0, 16)
        sha1.update(authChallenge, 0, 16)
        // Strip domain prefix if present (DOMAIN\user -> user)
        val cleanUser = username.substringAfterLast('\\')
        sha1.update(cleanUser.toByteArray(Charsets.US_ASCII))
        return sha1.digest().copyOfRange(0, 8)
    }

    fun ntPasswordHash(password: String): ByteArray {
        val utf16Le = password.toByteArray(Charsets.UTF_16LE)
        return md4(utf16Le)
    }

    fun ntPasswordHashHash(passwordHash: ByteArray): ByteArray = md4(passwordHash)

    private fun challengeResponse(challenge8: ByteArray, passwordHash16: ByteArray): ByteArray {
        val zPasswordHash = ByteArray(21)
        System.arraycopy(passwordHash16, 0, zPasswordHash, 0, 16)
        val out = ByteArray(24)
        val r1 = desEncrypt(challenge8, zPasswordHash.copyOfRange(0, 7))
        val r2 = desEncrypt(challenge8, zPasswordHash.copyOfRange(7, 14))
        val r3 = desEncrypt(challenge8, zPasswordHash.copyOfRange(14, 21))
        System.arraycopy(r1, 0, out, 0, 8)
        System.arraycopy(r2, 0, out, 8, 8)
        System.arraycopy(r3, 0, out, 16, 8)
        return out
    }

    private fun desEncrypt(clear8: ByteArray, key7: ByteArray): ByteArray {
        val key8 = expandDesKey7To8(key7)
        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key8, "DES"))
        return cipher.doFinal(clear8)
    }

    private fun expandDesKey7To8(k: ByteArray): ByteArray {
        val out = ByteArray(8)
        out[0] = (k[0].toInt() and 0xFE).toByte()
        out[1] = (((k[0].toInt() and 0x01) shl 7) or ((k[1].toInt() and 0xFC) ushr 1)).toByte()
        out[2] = (((k[1].toInt() and 0x03) shl 6) or ((k[2].toInt() and 0xF8) ushr 2)).toByte()
        out[3] = (((k[2].toInt() and 0x07) shl 5) or ((k[3].toInt() and 0xF0) ushr 3)).toByte()
        out[4] = (((k[3].toInt() and 0x0F) shl 4) or ((k[4].toInt() and 0xE0) ushr 4)).toByte()
        out[5] = (((k[4].toInt() and 0x1F) shl 3) or ((k[5].toInt() and 0xC0) ushr 5)).toByte()
        out[6] = (((k[5].toInt() and 0x3F) shl 2) or ((k[6].toInt() and 0x80) ushr 6)).toByte()
        out[7] = ((k[6].toInt() and 0x7F) shl 1).toByte()
        for (i in 0 until 8) {
            val b = out[i].toInt() and 0xFE
            val parity = Integer.bitCount(b) % 2
            out[i] = (b or (if (parity == 0) 1 else 0)).toByte()
        }
        return out
    }

    /**
     * Pure-Kotlin RFC 1320 MD4 implementation (since Java 17/Android omits MD4 from MessageDigest).
     */
    fun md4(input: ByteArray): ByteArray {
        val bitLen = input.size.toLong() * 8L
        val padLen = (56 - (input.size + 1) % 64 + 64) % 64
        val padded = ByteArray(input.size + 1 + padLen + 8)
        System.arraycopy(input, 0, padded, 0, input.size)
        padded[input.size] = 0x80.toByte()
        ByteBuffer.wrap(padded, padded.size - 8, 8).order(ByteOrder.LITTLE_ENDIAN).putLong(bitLen)

        var a = 0x67452301
        var b = 0xefcdab89.toInt()
        var c = 0x98badcfe.toInt()
        var d = 0x10325476

        val x = IntArray(16)
        var offset = 0
        while (offset < padded.size) {
            val buf = ByteBuffer.wrap(padded, offset, 64).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until 16) x[i] = buf.int

            val aa = a
            val bb = b
            val cc = c
            val dd = d

            fun rotl(v: Int, s: Int) = (v shl s) or (v ushr (32 - s))
            fun f(u: Int, v: Int, w: Int) = (u and v) or (u.inv() and w)
            fun g(u: Int, v: Int, w: Int) = (u and v) or (u and w) or (v and w)
            fun h(u: Int, v: Int, w: Int) = u xor v xor w

            // Round 1
            for (i in intArrayOf(0, 4, 8, 12)) {
                a = rotl(a + f(b, c, d) + x[i], 3)
                d = rotl(d + f(a, b, c) + x[i + 1], 7)
                c = rotl(c + f(d, a, b) + x[i + 2], 11)
                b = rotl(b + f(c, d, a) + x[i + 3], 19)
            }
            // Round 2
            for (i in 0 until 4) {
                a = rotl(a + g(b, c, d) + x[i] + 0x5a827999, 3)
                d = rotl(d + g(a, b, c) + x[i + 4] + 0x5a827999, 5)
                c = rotl(c + g(d, a, b) + x[i + 8] + 0x5a827999, 9)
                b = rotl(b + g(c, d, a) + x[i + 12] + 0x5a827999, 13)
            }
            // Round 3
            for (i in intArrayOf(0, 2, 1, 3)) {
                a = rotl(a + h(b, c, d) + x[i] + 0x6ed9eba1, 3)
                d = rotl(d + h(a, b, c) + x[i + 8] + 0x6ed9eba1, 9)
                c = rotl(c + h(d, a, b) + x[i + 4] + 0x6ed9eba1, 11)
                b = rotl(b + h(c, d, a) + x[i + 12] + 0x6ed9eba1, 15)
            }

            a += aa
            b += bb
            c += cc
            d += dd
            offset += 64
        }

        val out = ByteArray(16)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(a).putInt(b).putInt(c).putInt(d)
        return out
    }
}
