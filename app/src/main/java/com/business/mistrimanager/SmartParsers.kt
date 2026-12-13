package com.business.mistrimanager

import java.util.Calendar

data class BulkParseResult(
    val validNumbers: List<String>,
    val duplicateCount: Int,
    val invalidNumbers: List<String>
)

object NumberCleaner {
    fun parseBulkNumbers(rawText: String): BulkParseResult {
        val tokens = rawText.split(Regex("[,;\\n\\r\\t]+"))
        val seen = LinkedHashSet<String>()
        val invalid = mutableListOf<String>()
        var duplicates = 0

        for (raw in tokens) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue

            var digits = trimmed.replace(Regex("[^0-9]"), "")
            if (digits.startsWith("91") && digits.length == 12) {
                digits = digits.substring(2)
            } else if (digits.startsWith("880") && digits.length == 13) {
                digits = "0" + digits.substring(3)
            }

            if (digits.length in 10..11) {
                if (!seen.add(digits)) {
                    duplicates++
                }
            } else {
                invalid.add(trimmed)
            }
        }
        return BulkParseResult(seen.toList(), duplicates, invalid)
    }
}

object MultilingualVoiceParser {

    data class ExtractedForm(
        val name: String? = null,
        val location: String? = null,
        val category: TradeCategory? = null,
        val isTeamLeader: Boolean = false,
        val mistriCount: Int = 0,
        val laborCount: Int = 0,
        val dailyWage: String? = null,
        val availability: String? = null,
        val bulletNotes: String,
        val followUpMillis: Long? = null,
        val followUpLabel: String? = null
    )

    fun extractFromSpeech(speech: String): ExtractedForm {
        val text = speech.trim()
        val lower = text.lowercase()

        val category = when {
            lower.containsAny("রড", "rod", "bar bender", "सरिया") -> TradeCategory.ROD_MISTRI
            lower.containsAny("কাঠ", "carpenter", "wood", "बढ़ई") -> TradeCategory.KATH_MISTRI
            lower.containsAny("ইলেকট্রিক", "ইলেকট্রিশিয়ান", "electric", "बिजली") -> TradeCategory.ELECTRICIAN
            lower.containsAny("প্লাম্বার", "পাইপ", "plumb", "नल") -> TradeCategory.PLUMBER
            lower.containsAny("পেইন্টার", "রং", "paint", "पेंटर") -> TradeCategory.PAINTER
            lower.containsAny("রাজমিস্ত্রি", "রাজ", "mason", "राजमिस्त्री") -> TradeCategory.RAJ_MISTRI
            lower.containsAny("লেবার", "হেলপার", "জোগালে", "labor", "helper", "मजदूर", "लेबर") -> TradeCategory.LABORER
            else -> null
        }

        val mistriRegex = Regex("(\\d+)\\s*(?:জন\\s*)?(?:মিস্ত্রি|mistri|mason|मिस्त्री)", RegexOption.IGNORE_CASE)
        val laborRegex = Regex("(\\d+)\\s*(?:জন\\s*)?(?:লেবার|হেলপার|labor|helper|मजदूर|लेबर)", RegexOption.IGNORE_CASE)

        val mistriMatch = mistriRegex.find(text)
        val laborMatch = laborRegex.find(text)
        val mistriCount = mistriMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val laborCount = laborMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0

        val hasTeamKeywords = lower.containsAny("টিম", "দল", "লিডার", "team", "leader", "contractor", "ঠিকাদার", "ठेकेदार", "साथ")
        val isTeamLeader = hasTeamKeywords || (mistriCount + laborCount > 1)

        val nameRegex = Regex("(?:নাম|name|नाम)\\s*[:\\-]?\\s*([\\p{L}]+(?:\\s+[\\p{L}]+)?)", RegexOption.IGNORE_CASE)
        val extractedName = nameRegex.find(text)?.groupValues?.get(1)?.trim()

        val locRegex = Regex("(?:বাড়ি|বাড়ি|ঠিকানা|লোকেশন|জায়গা|from|address|location|पता|जगह)\\s*[:\\-]?\\s*([\\p{L}0-9\\s]+?)(?=,|।|\\.|মিস্ত্রি|লেবার|হাজিরা|টাকা|কল|$)", RegexOption.IGNORE_CASE)
        val extractedLocation = locRegex.find(text)?.groupValues?.get(1)?.trim()

        val wageRegex = Regex("(?:হাজিরা|রোজ|রেট|টাকা|rate|wage|rs|₹|रुपये)?\\s*(\\d{3,4})\\s*(?:টাকা|rs|₹|रुपये|per day)?", RegexOption.IGNORE_CASE)
        val wageMatch = wageRegex.find(text)
        val wageValue = wageMatch?.groupValues?.get(1)?.let { "₹$it / দিন" }

        val cal = Calendar.getInstance()
        var followUpMillis: Long? = null
        var followUpLabel: String? = null

        when {
            lower.containsAny("আগামীকাল", "কালকে", "tomorrow", "कल") -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 10)
                cal.set(Calendar.MINUTE, 0)
                followUpMillis = cal.timeInMillis
                followUpLabel = "আগামীকাল সকাল ১০:০০"
            }
            lower.containsAny("পরশু", "day after tomorrow", "परसों") -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                cal.set(Calendar.HOUR_OF_DAY, 10)
                cal.set(Calendar.MINUTE, 0)
                followUpMillis = cal.timeInMillis
                followUpLabel = "পরশু সকাল ১০:০০"
            }
        }

        val bullets = text.split(Regex("[,।\\.]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n") { "• $it" }

        return ExtractedForm(
            name = extractedName,
            location = extractedLocation,
            category = category,
            isTeamLeader = isTeamLeader,
            mistriCount = if (isTeamLeader) mistriCount else 0,
            laborCount = if (isTeamLeader) laborCount else 0,
            dailyWage = wageValue,
            availability = if (lower.containsAny("ফ্রি", "আসতে পারবে", "available", "free", "खाली")) "কাজের জন্য প্রস্তুত" else null,
            bulletNotes = bullets,
            followUpMillis = followUpMillis,
            followUpLabel = followUpLabel
        )
    }

    private fun String.containsAny(vararg words: String): Boolean = words.any { this.contains(it) }
}
