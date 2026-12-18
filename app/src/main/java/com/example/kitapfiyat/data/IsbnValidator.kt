package com.example.kitapfiyat.data

object IsbnValidator {
    fun normalize(raw: String): String {
        return raw.filter { it.isDigit() }
    }

    fun isValidIsbn13(raw: String): Boolean {
        val code = normalize(raw)
        if (code.length != 13) return false
        if (!code.startsWith("978") && !code.startsWith("979")) return false

        var sum = 0
        for (i in 0 until 13) {
            val digit = code[i] - '0'
            if (digit !in 0..9) return false
            sum += if (i % 2 == 0) digit else digit * 3
        }
        return sum % 10 == 0
    }
}
