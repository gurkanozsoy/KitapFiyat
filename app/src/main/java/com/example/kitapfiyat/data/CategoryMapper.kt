package com.example.kitapfiyat.data

import java.util.Locale

object CategoryMapper {
    const val MAX_AUTO_CATEGORIES = 2
    private val trLocale = Locale.forLanguageTag("tr-TR")

    private val splitRegex = Regex("[>»/|›]+")
    private val whitespaceRegex = Regex("\\s+")
    private val validFallbackRegex = Regex("^[\\p{L}][\\p{L}\\s\\-&]{1,23}$")

    private val genericSegments = setOf(
        "anasayfa",
        "ana sayfa",
        "home",
        "kitap",
        "kitaplar",
        "tüm kitaplar",
        "edebiyat ve kitap",
        "books",
        "book",
        "general",
        "diğer",
        "ürünler",
        "kategoriler",
        "çok satanlar",
        "yeni çıkanlar",
        "kampanya",
        "arama",
        "yayınlar"
    )

    private val keywordRules: List<Pair<String, List<String>>> = listOf(
        "Tarih" to listOf("tarih", "history", "osmanlı", "cumhuriyet", "savaş tarihi", "arkeoloji", "historical"),
        "Roman" to listOf("roman", "fiction", "novel", "öykü", "hikaye", "kurgu", "polisiye", "bilim kurgu", "fantastik", "thriller", "mystery"),
        "Edebiyat" to listOf("edebiyat", "literature", "deneme", "inceleme", "klasikler", "literary"),
        "Bilim" to listOf("bilim", "science", "fizik", "kimya", "biyoloji", "astronomi", "matematik", "tıp", "sağlık", "physics", "biology", "medicine"),
        "Felsefe" to listOf("felsefe", "philosophy", "düşünce", "mantık", "etik"),
        "Yazılım" to listOf("yazılım", "computer", "computers", "software", "programming", "bilgisayar", "bilişim", "teknoloji", "yapay zeka", "technology"),
        "Ekonomi" to listOf("ekonomi", "economics", "business", "finance", "işletme", "finans", "yönetim", "pazarlama"),
        "Biyografi" to listOf("biyografi", "biography", "autobiography", "memoir", "otobiyografi", "anı", "hatıra"),
        "Şiir" to listOf("şiir", "poetry", "poem"),
        "Psikoloji" to listOf("psikoloji", "psychology", "psikiyatri"),
        "Kişisel Gelişim" to listOf("kişisel gelişim", "self-help", "personal development", "motivasyon", "başarı"),
        "Sosyoloji" to listOf("sosyoloji", "sociology", "toplum", "siyaset", "politika", "political", "hukuk", "law"),
        "Din" to listOf("din", "religion", "islam", "mitoloji", "tasavvuf", "teoloji"),
        "Sanat" to listOf("sanat", "art", "music", "cinema", "müzik", "sinema", "mimarlık", "fotoğraf", "tasarım"),
        "Çocuk" to listOf("çocuk", "juvenile", "children", "gençlik", "masal", "çizgi roman", "comics", "manga"),
        "Eğitim" to listOf("eğitim", "education", "study", "sınav", "ders", "sözlük", "dil", "language"),
        "Gezi" to listOf("gezi", "travel", "seyahat", "rehber")
    )

    fun extractMainCategories(
        rawCategories: List<String>,
        maxCount: Int = MAX_AUTO_CATEGORIES
    ): List<String> {
        if (rawCategories.isEmpty() || maxCount <= 0) return emptyList()

        val result = mutableListOf<String>()
        val seenKeys = mutableSetOf<String>()

        for (raw in rawCategories) {
            val segments = raw.split(splitRegex)
                .map { it.replace(whitespaceRegex, " ").trim() }
                .filter { it.isNotEmpty() && it.lowercase(trLocale) !in genericSegments }

            if (segments.isEmpty()) continue

            // Breadcrumb / hiyerarşi içindeki ilk anlamlı ana kategoriyi önceliklendirir.
            val primarySegment = segments.first()
            val mapped = mapSegmentToMainCategory(primarySegment)
                ?: segments.drop(1).firstNotNullOfOrNull { mapSegmentToMainCategory(it) }
                ?: fallbackCategory(primarySegment)
                ?: continue

            val key = mapped.lowercase(trLocale)
            if (seenKeys.add(key)) {
                result.add(mapped)
                if (result.size >= maxCount) break
            }
        }

        return result
    }

    private fun mapSegmentToMainCategory(segment: String): String? {
        val lower = segment.lowercase(trLocale)
        for ((canonical, keywords) in keywordRules) {
            if (keywords.any { kw -> lower.contains(kw) }) {
                return canonical
            }
        }
        return null
    }

    private fun fallbackCategory(segment: String): String? {
        val cleaned = segment.replace(whitespaceRegex, " ").trim()
        if (!validFallbackRegex.matches(cleaned)) return null
        val lower = cleaned.lowercase(trLocale)
        if (lower in genericSegments) return null
        return cleaned.split(" ").joinToString(" ") { word ->
            word.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(trLocale) else ch.toString()
            }
        }
    }
}
