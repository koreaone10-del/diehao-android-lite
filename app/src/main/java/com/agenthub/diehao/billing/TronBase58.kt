package com.agenthub.diehao.billing

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure-Kotlin Base58Check codec for validating and converting Tron addresses
 * between Base58 ('T...') and Hex ('41...').
 */
object TronBase58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val BASE = BigInteger.valueOf(58)

    fun isValidTronAddress(address: String): Boolean {
        return runCatching {
            val hex = base58CheckToHex(address)
            hex.length == 42 && hex.startsWith("41")
        }.getOrDefault(false)
    }

    fun base58CheckToHex(input: String): String {
        val raw = decodeBase58(input)
        require(raw.size >= 5) { "Invalid Base58Check length" }
        val payload = raw.copyOfRange(0, raw.size - 4)
        val checksum = raw.copyOfRange(raw.size - 4, raw.size)
        val expected = doubleSha256(payload).copyOfRange(0, 4)
        require(checksum.contentEquals(expected)) { "Invalid Base58Check checksum" }
        return payload.toHex()
    }

    fun hexToBase58Check(hexInput: String): String {
        val clean = hexInput.lowercase().removePrefix("0x")
        val normalized = if (clean.length == 40) "41$clean" else clean
        val payload = normalized.hexToBytes()
        val checksum = doubleSha256(payload).copyOfRange(0, 4)
        return encodeBase58(payload + checksum)
    }

    private fun doubleSha256(bytes: ByteArray): ByteArray {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(md.digest(bytes))
    }

    private fun decodeBase58(input: String): ByteArray {
        var value = BigInteger.ZERO
        for (ch in input) {
            val digit = ALPHABET.indexOf(ch)
            require(digit >= 0) { "Invalid Base58 char: $ch" }
            value = value.multiply(BASE).add(BigInteger.valueOf(digit.toLong()))
        }
        val bytes = value.toByteArray()
        val stripped = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        val leadingZeros = input.takeWhile { it == '1' }.count()
        return ByteArray(leadingZeros) + stripped
    }

    private fun encodeBase58(input: ByteArray): String {
        var value = BigInteger(1, input)
        val sb = StringBuilder()
        while (value > BigInteger.ZERO) {
            val divRem = value.divideAndRemainder(BASE)
            sb.append(ALPHABET[divRem[1].toInt()])
            value = divRem[0]
        }
        for (b in input) {
            if (b == 0.toByte()) sb.append('1') else break
        }
        return sb.reverse().toString()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0) { "Odd hex string length" }
        return ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
