// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.content.res.Configuration
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyDetector
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestedWords
import helium314.keyboard.latin.utils.prefs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlin.concurrent.thread

/** Learns to which side the finger misses, and moves the touch area of the keys accordingly. Nothing leaves the phone. */
object TouchLearner {
    const val PREF_LEARN = "touch_learn"
    const val DEFAULT_LEARN = true
    const val PREF_EXPECT = "touch_expect"
    const val DEFAULT_EXPECT = true
    private const val PREF_MODEL = "touch_model"
    private const val SAVE_EVERY = 20
    private val PERSONAL = listOf(Dictionary.TYPE_USER_HISTORY, Dictionary.TYPE_USER, Dictionary.TYPE_CONTACTS)

    private var model: TouchModel? = null
    private var enabled = DEFAULT_LEARN
    private var expect = DEFAULT_EXPECT
    @Volatile private var letters: NextLetters? = null
    /** Null until loaded. */
    @Volatile var words: NextWords? = null
        private set
    private var loading = false
    private var expectedAfter: Any? = null
    private var expected: Map<Char, Int>? = null
    private val nothingLearned = TouchModel()

    /** Tells the word being written, or null where nothing should be expected, like in passwords. */
    var currentWord: () -> String? = { null }
    /** The word before the current one, [NextWords.START] if there is none. */
    var previousWord: () -> String? = { null }
    /** The suggestions on screen, among them the words learned from the user. */
    var suggestions: () -> SuggestedWords? = { null }
    private val trail = TapTrail()
    private var pending = emptyList<Pair<Char, TouchOffset>>()
    private var unsaved = 0

    /** The sentence being typed in the exercise, null outside of it. */
    var exercise by mutableStateOf<String?>(null)
        private set
    var exercisePosition by mutableStateOf(0)
        private set

    fun load(context: Context): TouchModel {
        enabled = context.prefs().getBoolean(PREF_LEARN, DEFAULT_LEARN)
        readExpect(context)
        return model ?: TouchModel.fromJson(context.prefs().getString(PREF_MODEL, null)).also { model = it }
    }

    private fun readExpect(context: Context) {
        expect = context.prefs().getBoolean(PREF_EXPECT, DEFAULT_EXPECT)
        if (letters != null || loading) return
        loading = true
        val assets = context.applicationContext.assets
        thread {
            fun lines(file: String) = assets.open(file).bufferedReader().use { it.readLines() }.asSequence()
            runCatching {
                words = NextWords(lines("next_words_pt.txt"))
                letters = NextLetters(lines("next_letters_pt.txt"))
            }
        }
    }

    private fun expectedNow(): Map<Char, Int>? {
        // while another finger is still down, its letter is not in the word yet
        if (!expect || PointerTracker.getActivePointerTrackerCount() > 1) return null
        val word = currentWord() ?: return null
        val shown = suggestions()
        val state = Triple(word, shown?.let { System.identityHashCode(it) }, letters != null)
        if (state != expectedAfter) {
            val following = previousWord()?.let { words?.after(it) } ?: emptyList()
            val personal = shown?.suggestedWordInfoList.orEmpty()
                .filter { it.sourceDict.mDictType in PERSONAL }.map { it.word }
            expected = letters?.let { NextWords.mix(word, it.after(word), following, personal) }
            expectedAfter = state
        }
        return expected
    }

    fun save(context: Context) {
        enabled = context.prefs().getBoolean(PREF_LEARN, DEFAULT_LEARN)
        readExpect(context)
        if (unsaved == 0) return
        unsaved = 0
        context.prefs().edit { putString(PREF_MODEL, model?.toJson()) }
    }

    fun forget(context: Context) {
        model = TouchModel()
        pending = emptyList()
        trail.clear()
        unsaved = 0
        context.prefs().edit { remove(PREF_MODEL) }
    }

    fun startExercise(sentence: String) {
        trail.clear()
        exercise = sentence
        exercisePosition = 0
    }

    fun stopExercise(context: Context) {
        exercise = null
        save(context)
    }

    private fun usable(keyboard: Keyboard): Boolean {
        val values = Settings.getValues() ?: return false
        return keyboard.mId.element.isAlphabet && !values.mOneHandedModeEnabled && !values.mIsSplitKeyboardEnabled
            && values.mDisplayOrientation != Configuration.ORIENTATION_LANDSCAPE
    }

    private fun letterOf(code: Int): Char? = when {
        code == Constants.CODE_SPACE -> TouchModel.SPACE
        code in 1..0xffff && Character.isLetter(code) -> code.toChar().lowercaseChar()
        else -> null
    }

    private fun keyFor(keyboard: Keyboard, letter: Char): Key? =
        keyboard.getKey(letter.code) ?: keyboard.getKey(letter.uppercaseChar().code)

    private fun offset(key: Key, x: Int, y: Int) = TouchOffset(
        (x - key.x - key.width / 2f) / (key.width + key.horizontalGap),
        (y - key.y - key.height / 2f) / (key.height + key.verticalGap),
    )

    /** @return the key the finger aimed at, given the one it touched; only letters and space ever change */
    @JvmStatic
    fun correct(keyboard: Keyboard, touched: Key?, x: Int, y: Int): Key? {
        if (touched == null || exercise != null || letterOf(touched.code) == null || !usable(keyboard)) return touched
        val next = expectedNow()
        if (!enabled && next == null) return touched
        val known = model?.takeIf { enabled } ?: nothingLearned
        val near = keyboard.getNearestKeys(x, y).filter { letterOf(it.code) != null }
        val areas = near.map { key -> key.hitBox.let { KeyArea(letterOf(key.code)!!, it.left, it.top, it.right, it.bottom) } }
        val best = known.pick(areas, x, y, next) ?: return touched
        return near[areas.indexOf(best)]
    }

    /** The touch point without the usual miss, so the word correction does not count the miss again. */
    fun centered(keyboard: Keyboard?, code: Int, x: Int, y: Int): Pair<Int, Int> {
        val letter = letterOf(code)
        val known = model
        if (keyboard == null || letter == null || known == null || !enabled || !Constants.isValidCoordinate(x) || !usable(keyboard)) return x to y
        val key = keyFor(keyboard, letter) ?: return x to y
        val offset = known.offset(letter)
        return (x - offset.x * (key.width + key.horizontalGap)).toInt().coerceIn(0, keyboard.mOccupiedWidth - 1) to
            (y - offset.y * (key.height + key.verticalGap)).toInt().coerceIn(0, keyboard.mOccupiedHeight - 1)
    }

    /**
     *  @param app the app the user is writing in
     *  @return true if the tap belongs to the exercise and must not write anything
     */
    fun onTap(context: Context, app: String?, keyboard: Keyboard?, code: Int, x: Int, y: Int): Boolean {
        // the exercise may still be open in the background, that must never block writing somewhere else
        if (exercise != null && app != context.packageName) stopExercise(context)
        val sentence = exercise
        if (sentence != null) {
            val aim = sentence.getOrNull(exercisePosition)
            if (aim != null && keyboard != null && usable(keyboard) && Constants.isValidCoordinate(x)) {
                val key = keyFor(keyboard, aim) ?: return true
                val offset = offset(key, x, y)
                // a tap far away was no miss, wait for the right one
                if (key.squaredDistanceToEdge(x, y) <= key.height * key.height * 0.7f) {
                    load(context).add(aim, offset.x, offset.y, 2f)
                    unsaved++
                    exercisePosition++
                }
            }
            return true
        }
        if (!enabled || keyboard == null) return false
        val letter = letterOf(code)
        when {
            code == helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.DELETE -> trail.erase()
            letter == null || letter == TouchModel.SPACE -> Unit // the word ends, see onWord
            !usable(keyboard) || !Constants.isValidCoordinate(x) -> trail.clear()
            else -> trail.type(Tap(letter) { aim -> keyFor(keyboard, aim)?.let { offset(it, x, y) } })
        }
        return false
    }

    /** Called after the tap was handled, so nothing of a finished word stays for the next one. */
    fun afterTap(code: Int) {
        if (code == Constants.CODE_SPACE || code == Constants.CODE_ENTER || code > 0 && !Character.isLetter(code)) trail.clear()
    }

    @JvmStatic
    fun onWord(context: Context, written: String, final: String) {
        val values = Settings.getValues()
        if (!enabled || values == null || values.mIncognitoModeEnabled || values.mInputAttributes.mIsPasswordField) return trail.clear()
        // the word before counts only now, because erasing right after a correction undoes it
        learnPending(context)
        pending = trail.finish(written, final).mapNotNull { (tap, aim) -> tap.offsetTo(aim)?.let { aim to it } }
    }

    @JvmStatic
    fun onCorrectionUndone() {
        pending = emptyList()
    }

    private fun learnPending(context: Context) {
        if (pending.isEmpty()) return
        val known = load(context)
        pending.forEach { (letter, offset) -> known.add(letter, offset.x, offset.y) }
        unsaved += pending.size
        pending = emptyList()
        if (unsaved >= SAVE_EVERY) save(context)
    }
}

/** Finds the key for a touch on the main keyboard, with what was learned about the user's finger. */
class LearnedKeyDetector(hysteresis: Float, hysteresisForSliding: Float) : KeyDetector(hysteresis, hysteresisForSliding) {
    override fun detectHitKey(x: Int, y: Int): Key? {
        val touched = super.detectHitKey(x, y)
        return TouchLearner.correct(keyboard ?: return touched, touched, getTouchX(x), getTouchY(y))
    }
}
