// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Area of a key on the keyboard, in pixels. */
class KeyArea(val letter: Char, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    /** How far the point is from this area, negative when inside. */
    fun distance(x: Float, y: Float) = max(max(left - x, x - right), max(top - y, y - bottom))

    /** How far off the middle, squared, in units of the usual spread. The space bar is hit anywhere along its width. */
    fun spread(x: Float, y: Float, width: Int): Float {
        val half = width / 2f
        val offX = max(max(left + half - x, x - (right - half)), 0f) / (width * 0.31f)
        val offY = (y - (top + bottom) / 2f) / ((bottom - top) * 0.25f)
        return (offX * offX + offY * offY) / 2
    }

    /** Who hits the very middle means this key, however unusual the word. */
    fun isMiddle(x: Int, y: Int, width: Int): Boolean {
        val sideX = (right - left) / 2f - width * 0.26f
        val sideY = (bottom - top) * 0.24f
        return x > left + sideX && x < right - sideX && y > top + sideY && y < bottom - sideY
    }
}

/** Distance from the middle of a key, in parts of the key's width and height. */
data class TouchOffset(val x: Float, val y: Float)

/**
 *  Where the finger usually lands when it aims at a key. Holds only averages per key, never what was written.
 *  Few taps on a key count little: then the general tendency of the hand is used instead.
 */
class TouchModel {
    private class Average(var count: Float = 0f, var x: Float = 0f, var y: Float = 0f) {
        fun add(newX: Float, newY: Float, weight: Float) {
            // old taps fade, so the average follows a new phone case or another way to hold the phone
            count = min(count + weight, MAX_COUNT)
            x += (newX - x) * weight / count
            y += (newY - y) * weight / count
        }
    }

    private val keys = HashMap<Char, Average>()
    private var hand = TouchOffset(0f, 0f)

    /** Taps known by now, limited for each key. */
    val taps get() = keys.values.sumOf { it.count.toDouble() }.toInt()
    val general get() = hand

    fun add(letter: Char, x: Float, y: Float, weight: Float = 1f) {
        if (abs(x) > MAX_DISTANCE && letter != SPACE || abs(y) > MAX_DISTANCE) return // aimed at something else
        keys.getOrPut(letter) { Average() }.add(if (letter == SPACE) 0f else x, y, weight)
        updateHand()
    }

    private fun updateHand() {
        val letters = keys.filterKeys { it != SPACE }.values
        val countX = letters.sumOf { it.count.toDouble() }.toFloat()
        val countY = keys.values.sumOf { it.count.toDouble() }.toFloat()
        hand = TouchOffset(
            letters.sumOf { (it.x * it.count).toDouble() }.toFloat() / (countX + TRUST_HAND),
            keys.values.sumOf { (it.y * it.count).toDouble() }.toFloat() / (countY + TRUST_HAND),
        )
    }

    fun offset(letter: Char): TouchOffset {
        val own = keys[letter] ?: Average()
        val x = (own.x * own.count + hand.x * TRUST_KEY) / (own.count + TRUST_KEY)
        val y = (own.y * own.count + hand.y * TRUST_KEY) / (own.count + TRUST_KEY)
        return TouchOffset(if (letter == SPACE) 0f else x.coerceIn(-LIMIT_X, LIMIT_X), y.coerceIn(-LIMIT_Y, LIMIT_Y))
    }

    /**
     *  The key the finger most likely aimed at. Without anything learned or expected, it is the one that was touched.
     *  @param next how unlikely each letter is to come next, see [NextLetters]
     */
    fun pick(areas: List<KeyArea>, x: Int, y: Int, next: Map<Char, Int>? = null): KeyArea? {
        if (areas.isEmpty()) return null
        fun x(area: KeyArea) = x - offset(area.letter).x * (area.right - area.left)
        fun y(area: KeyArea) = y - offset(area.letter).y * (area.bottom - area.top)
        if (next == null) return areas.minByOrNull { it.distance(x(it), y(it)) }
        // keys are about as wide as this, the space bar is not
        val width = areas.minOf { it.right - it.left }
        areas.firstOrNull { it.isMiddle(x, y, width) }?.let { return it }
        // taps spread around the middle of a key like a normal distribution, joined with the chance of the letter (Bayes)
        return areas.minByOrNull {
            it.spread(x(it), y(it), width) + LN_2 * min(next[it.letter]?.toFloat() ?: MAX_LEVEL, MAX_LEVEL)
        }
    }

    fun toJson(): String {
        val json = JSONObject()
        keys.forEach { (letter, a) -> json.put(letter.toString(), "${a.count} ${a.x} ${a.y}") }
        return json.toString()
    }

    companion object {
        const val SPACE = ' '
        private const val MAX_COUNT = 60f
        private const val MAX_DISTANCE = 1.4f
        private const val TRUST_HAND = 20f
        private const val TRUST_KEY = 10f
        // the middle of a key must always give that key
        private const val LIMIT_X = 0.35f
        private const val LIMIT_Y = 0.3f
        // no letter counts as less likely than 1 %, or names and slang get hard to write
        private const val MAX_LEVEL = 6.6f
        private const val LN_2 = 0.6931f

        fun fromJson(text: String?): TouchModel {
            val model = TouchModel()
            runCatching {
                val json = JSONObject(text ?: return model)
                for (key in json.keys()) {
                    val (count, x, y) = json.getString(key).split(" ").map { it.toFloat() }
                    if (count > 0 && x.isFinite() && y.isFinite()) model.keys[key.single()] = Average(count, x, y)
                }
            }
            model.updateHand()
            return model
        }
    }
}

/** One tap: the letter that came out, and where the finger was relative to any other letter. */
class Tap(val letter: Char, val offsetTo: (Char) -> TouchOffset?)

/** Follows the word being typed and says which taps teach something. */
class TapTrail {
    private val typed = ArrayList<Tap>()
    private val erased = HashMap<Int, Tap>()
    private val fixes = ArrayList<Pair<Tap, Char>>()

    fun type(tap: Tap) {
        val wrong = erased.remove(typed.size)
        // wrote one letter, erased it and wrote its neighbor: the first tap aimed at the neighbor
        if (wrong != null && wrong.letter != tap.letter) fixes.add(wrong to tap.letter)
        typed.add(tap)
    }

    fun erase() {
        if (typed.isEmpty()) return clear()
        val tap = typed.removeAt(typed.lastIndex)
        erased[typed.size] = tap
    }

    fun clear() {
        typed.clear()
        erased.clear()
        fixes.clear()
    }

    /** @return the taps and the letters they aimed at, for the word [written] that became [final] */
    fun finish(written: String, final: String): List<Pair<Tap, Char>> {
        val result = ArrayList(fixes)
        // anything else (chosen suggestion, sliding, cursor moved) does not say what each tap aimed at
        if (written.length == typed.size && final.length == typed.size) {
            val aims = typed.mapIndexed { i, tap -> tap to if (sameKey(tap.letter, final[i])) tap.letter else plain(final[i]) }
            if (aims.count { (tap, aim) -> tap.letter != aim } * 2 <= typed.size) result.addAll(aims)
        }
        clear()
        return result
    }

    companion object {
        fun plain(char: Char): Char {
            val lower = char.lowercaseChar()
            return if (lower == 'ç') lower else java.text.Normalizer.normalize(lower.toString(), java.text.Normalizer.Form.NFD)[0]
        }
        // "c" for "ç" may be on purpose, so it says nothing about the finger
        private fun sameKey(typed: Char, final: Char) = typed == plain(final) || typed == 'c' && plain(final) == 'ç'
    }
}
