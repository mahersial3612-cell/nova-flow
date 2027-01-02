package com.novaflow.assistant.core

/** Matches what was heard ("my father", "علی") to names saved in the phone. Pure Kotlin. */
object ContactMatcher {
    private val relations = listOf(
        listOf("father", "dad", "papa", "abbu", "abu", "abba", "baba", "ابو", "ابا", "بابا", "پاپا", "والد"),
        listOf("mother", "mom", "mum", "mama", "ammi", "ami", "amma", "امی", "اماں", "ماما", "والدہ"),
        listOf("brother", "bhai", "بھائی"),
        listOf("sister", "behan", "baji", "api", "بہن", "باجی", "آپی"),
        listOf("wife", "begum", "بیوی", "بیگم"),
        listOf("husband", "شوہر"),
    )

    /** The spoken name, plus other names people commonly save that relative under. */
    fun aliases(spoken: String): List<String> {
        val name = spoken.lowercase()
            .replace(Regex("\\s+(using|on|with) (the |my )?(phone|sim|mobile)$"), "")
            .replace(Regex("^(my|to my|میرے|میری|اپنے|اپنی|mere|meri|apne) "), "")
            .trim()
        val group = relations.firstOrNull { name in it }
        return if (group == null) listOf(name) else listOf(name) + group.filter { it != name }
    }

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Every spoken word appears as a whole word in the contact's name. */
    fun exact(alias: String, contact: String): Boolean {
        val have = words(contact)
        val want = words(alias)
        return want.isNotEmpty() && want.all { it in have }
    }

    private val urdu = mapOf(
        'ب' to "b", 'پ' to "p", 'ت' to "t", 'ٹ' to "t", 'ث' to "s", 'ج' to "j", 'چ' to "ch", 'ح' to "h",
        'خ' to "kh", 'د' to "d", 'ڈ' to "d", 'ذ' to "z", 'ر' to "r", 'ڑ' to "r", 'ز' to "z", 'ژ' to "z",
        'س' to "s", 'ش' to "sh", 'ص' to "s", 'ض' to "z", 'ط' to "t", 'ظ' to "z", 'غ' to "gh", 'ف' to "f",
        'ق' to "k", 'ک' to "k", 'گ' to "g", 'ل' to "l", 'م' to "m", 'ن' to "n", 'ہ' to "h", 'ھ' to "h",
    )

    /** Consonant outline of a word, so that علی and Ali compare equal. */
    fun skeleton(word: String): String {
        val w = word.lowercase()
        if (w.isEmpty()) return ""
        val isUrdu = w.any { it in '\u0600'..'\u06FF' }
        var out = if (isUrdu) {
            buildString {
                w.forEachIndexed { i, c ->
                    when {
                        i == 0 && c in "اآعای" -> append("a")
                        i == 0 && c == 'و' -> append("w")
                        i == 0 && c == 'ی' -> append("y")
                        else -> append(urdu[c].orEmpty())
                    }
                }
            }
        } else {
            val s = w.replace("ph", "f").replace('q', 'k').replace('c', 'k').replace('v', 'w')
            buildString {
                s.forEachIndexed { i, c ->
                    when {
                        i == 0 && c in "aeiou" -> append("a")
                        i == 0 -> append(c)
                        c !in "aeiouyw" -> append(c)
                    }
                }
            }
        }
        out = out.replace("kh", "K").replace("ch", "C").replace(Regex("(.)\\1+"), "$1")
        if (out.length > 1) out = out.removeSuffix("h")
        return out
    }

    /** A loose match across scripts. Results must always be shown to the user to pick from. */
    fun soundsLike(alias: String, contact: String): Boolean {
        val have = words(contact).map(::skeleton)
        val want = words(alias).map(::skeleton)
        return want.isNotEmpty() && want.all { it.length >= 2 && it in have }
    }
}
