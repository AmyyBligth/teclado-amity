// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

/** Swaps things that look private for markers before a text leaves the phone, and puts them back in the answer. */
class PrivateData {
    private val found = mutableListOf<String>()

    fun hide(text: String): String = patterns.fold(text) { current, pattern ->
        pattern.replace(current) { match ->
            // keep the "senha:" part readable, only the value is private
            val value = (if (match.groups.size > 1) match.groups[1] else null) ?: match.groups[0]!!
            // an earlier pattern already hid it
            if (MARKER.containsMatchIn(value.value)) return@replace match.value
            val index = found.indexOf(value.value).takeIf { it >= 0 } ?: found.size.also { found += value.value }
            match.value.removeSuffix(value.value) + "[dado ${index + 1}]"
        }
    }

    fun restore(text: String) = MARKER.replace(text) { found.getOrNull(it.groupValues[1].toInt() - 1) ?: it.value }

    companion object {
        private val MARKER = Regex("\\[dado (\\d{1,3})]")
        private val patterns = listOf(
            Regex("\\b(?:senha|password|cvv|pin)\\s*(?:é|eh|:|=|-)\\s*(\\S+)", RegexOption.IGNORE_CASE),
            Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+"),
            Regex("\\bAIza[\\w-]{20,}|\\bAQ\\.[\\w-]{20,}|\\bsk-[\\w-]{20,}"), // API keys
            Regex("\\d(?:[ .\\-]?\\d){6,}"), // documents, cards, phone numbers
            Regex("(?<![\\d.,])\\d{6}(?![\\d.,]*\\d)"), // codes sent by SMS
        )
    }
}
