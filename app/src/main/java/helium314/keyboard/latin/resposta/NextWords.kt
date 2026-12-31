// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 *  Which Portuguese words usually follow a word, like "dia" after "bom".
 *  The table is made from lists of common sentences by tools/proximas-letras/gerar.py.
 */
class NextWords(lines: Sequence<String>) {
    // "bom:dia 90 trabalho 12"
    private val table = lines.filter { ':' in it }.associate { it.substringBefore(':') to it.substringAfter(':') }

    /** @return words with their weight, the most common first */
    fun after(previous: String): List<Pair<String, Int>> {
        val word = previous.lowercase().let { SHORT[it] ?: it }
        val entry = table[word] ?: table[plain(word)] ?: return emptyList()
        return entry.split(' ').chunked(2).mapNotNull { (w, n) -> w to (n.toIntOrNull() ?: return@mapNotNull null) }
    }

    companion object {
        /** Stands for the word before the first one of a sentence. */
        const val START = "^"
        private const val MAX_LEVEL = 6
        private val SHORT = mapOf("vc" to "você", "vcs" to "vocês", "tb" to "também", "tbm" to "também", "q" to "que", "pq" to "porque",
            "mt" to "muito", "mto" to "muito", "n" to "não", "nao" to "não", "td" to "tudo", "hj" to "hoje", "to" to "tô", "ta" to "tá", "eh" to "é")

        fun plain(word: String) = String(CharArray(word.length) { TapTrail.plain(word[it]) })

        /**
         *  Joins what is known about single words with the sentence and the words this person uses.
         *  @param letters see [NextLetters.after]
         *  @param following see [after]
         *  @param personal words learned from this person that fit here, the best first
         */
        fun mix(word: String, letters: Map<Char, Int>?, following: List<Pair<String, Int>>, personal: List<String>): Map<Char, Int>? {
            val start = plain(word)
            val chances = HashMap<Char, Double>()
            letters?.forEach { (c, level) -> chances[c] = 2.0.pow(-level) }
            fun add(words: List<Pair<String, Double>>, strength: (Double) -> Double) {
                val fitting = words.map { plain(it.first) to it.second }.filter { it.first.startsWith(start) }
                val sum = fitting.sumOf { it.second }
                if (sum <= 0) return
                val share = strength(sum)
                chances.keys.toList().forEach { chances[it] = chances[it]!! * (1 - share) }
                for ((w, n) in fitting) {
                    val c = w.getOrNull(start.length) ?: TouchModel.SPACE
                    chances[c] = (chances[c] ?: 0.0) + share * n / sum
                }
            }
            val all = following.sumOf { it.second }.toDouble()
            // the fewer known sentences go on like this, the less they count
            add(following.map { it.first to it.second.toDouble() }) { 0.6 * it / (it + all * 0.05) }
            add(personal.mapIndexed { i, w -> w to 1.0 / (i + 1) }) { 0.3 }
            if (chances.isEmpty()) return null
            return chances.mapValues { (-log2(it.value)).roundToInt().coerceAtLeast(0) }.filterValues { it <= MAX_LEVEL }
        }
    }
}
