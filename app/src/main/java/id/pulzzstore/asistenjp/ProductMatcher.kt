package id.pulzzstore.asistenjp

import org.json.JSONArray
import java.util.Locale

data class MatchResult(
    val productId: String,
    val productName: String,
    val score: Int,
    val matchedKeywords: List<String>,
    val replyTemplate: String
)

object ProductMatcher {

    private val buyerIndicators = listOf(
        "beli dong", "mau beli", "order kak", "cara order", "transfer kemana",
        "tf kemana", "qris", "dana", "ovo", "gopay", "sudah tf", "udah tf",
        "bukti tf", "done tf", "masih ada?", "ready kak?", "harga berapa",
        "brp kak", "berapa kak", "tanya kak", "min mau", "bg mau", "kak mau"
    )

    private val adminFormatIndicators = listOf(
        "open", "ready", "list", "format", "jasun", "jaspost", "jp",
        "followers", "likes", "views", "reaction", "saluran", "channel",
        "garansi", "refill", "non drop", "permanen", "proses", "max",
        "start", "speed", "min", "harga", "pricelist", "reseller"
    )

    fun normalize(input: String): String {
        return input
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Heuristic guard to prevent accidentally recording normal buyer inquiries
     * as admin jaspost format templates.
     */
    fun looksLikeBuyerMessage(rawText: String): Boolean {
        val text = rawText.lowercase(Locale.ROOT).trim()
        if (text.length < 18) return true
        val buyerHits = buyerIndicators.count { text.contains(it) }
        val adminHits = adminFormatIndicators.count { text.contains(it) }
        if (buyerHits >= 1 && adminHits <= 1) return true
        if (text.endsWith("?") && adminHits < 2) return true
        return false
    }

    /**
     * Builds a short structural fingerprint to deduplicate admin message formats.
     */
    fun formatFingerprint(rawText: String): String {
        val norm = normalize(rawText)
        if (norm.isEmpty()) return ""
        val tokens = norm.split(" ")
            .filter { it.length >= 2 && !it.all { ch -> ch.isDigit() } }
            .take(14)
        return tokens.joinToString("-")
    }

    /**
     * Pure product-keyword matching without any group name or seller phone requirement.
     * Multi-word exact phrases score +3, single words score +1, unique hit bonus +1 per 2 hits.
     */
    fun match(rawText: String, productsJson: JSONArray, minScore: Int): MatchResult? {
        val normText = normalize(rawText)
        if (normText.isEmpty()) return null
        val paddedText = " $normText "
        val wordSet = normText.split(" ").toSet()

        var best: MatchResult? = null

        for (i in 0 until productsJson.length()) {
            val item = productsJson.optJSONObject(i) ?: continue
            if (!item.optBoolean("enabled", true)) continue

            val excludes = jsonArrayToList(item.optJSONArray("excludeKeywords"))
            val blocked = excludes.any { ex ->
                val nex = normalize(ex)
                nex.isNotEmpty() && paddedText.contains(" $nex ")
            }
            if (blocked) continue

            val keywords = jsonArrayToList(item.optJSONArray("keywords"))
            val matched = mutableListOf<String>()
            var score = 0

            for (kw in keywords) {
                val nkw = normalize(kw)
                if (nkw.isEmpty()) continue
                if (nkw.contains(" ")) {
                    if (paddedText.contains(" $nkw ")) {
                        score += 3
                        matched.add(kw.trim())
                    }
                } else {
                    if (wordSet.contains(nkw) || (nkw.length >= 4 && normText.contains(nkw))) {
                        score += 1
                        matched.add(kw.trim())
                    }
                }
            }

            if (matched.size >= 2) {
                score += matched.size / 2
            }

            if (score >= minScore && (best == null || score > best.score)) {
                best = MatchResult(
                    productId = item.optString("id", ""),
                    productName = item.optString("name", "Produk"),
                    score = score,
                    matchedKeywords = matched.distinct(),
                    replyTemplate = item.optString("replyTemplate", "")
                )
            }
        }
        return best
    }

    fun extractKeywords(rawText: String): JSONArray {
        val norm = normalize(rawText)
        val found = adminFormatIndicators.filter { ind ->
            val n = normalize(ind)
            norm.contains(n)
        }.take(6)
        return JSONArray(found)
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i, "").trim()
            if (v.isNotEmpty()) list.add(v)
        }
        return list
    }
}
