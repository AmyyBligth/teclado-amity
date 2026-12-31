// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

/**
 *  How likely each letter is to come next in a Portuguese word, or a space where the word may end.
 *  The table is made from the bundled dictionary by tools/proximas-letras/gerar.py.
 */
class NextLetters(lines: Sequence<String>) {
    // context to pairs of level and letters, like "0g4z": each level is half as likely as the one before
    private val table = lines.filter { ':' in it }.associate { it.substringBefore(':') to it.substringAfter(':') }

    /** @return for each letter how unlikely it is, 0 is almost certain, or null if nothing is known about [word] */
    fun after(word: String): Map<Char, Int>? {
        val plain = String(CharArray(word.length) { TapTrail.plain(word[it]) })
        val entry = table["^$plain"] ?: (if (plain.length >= 3) table[plain.takeLast(3)] else null) ?: return null
        val result = HashMap<Char, Int>()
        var level = 0
        for (c in entry) if (c.isDigit()) level = c.digitToInt() else result[if (c == '_') TouchModel.SPACE else c] = level
        return result
    }
}
