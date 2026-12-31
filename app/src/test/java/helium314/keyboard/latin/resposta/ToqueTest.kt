// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ToqueTest {
    // ten keys of 100x150 a row, like on a phone
    private val areas = listOf("qwertyuiop", "asdfghjklç", "zxcvbnm").flatMapIndexed { row, letters ->
        letters.mapIndexed { i, c ->
            val left = i * 100 + if (row == 2) 150 else 0
            KeyArea(c, left, row * 150, left + 100, row * 150 + 150)
        }
    } + KeyArea(' ', 280, 450, 720, 600)

    private fun area(c: Char) = areas.first { it.letter == c }

    @Test fun nothingLearnedChangesNothing() {
        val model = TouchModel()
        for (a in areas) for (x in a.left + 1 until a.right step 7) for (y in a.top + 1 until a.bottom step 7)
            assertEquals(a.letter, model.pick(areas, x, y)?.letter)
    }

    @Test fun middleOfKeyAlwaysGivesThatKey() {
        for (side in listOf(-1f, 1f)) for (height in listOf(-1f, 1f)) {
            val model = TouchModel()
            repeat(500) { for (a in areas) model.add(a.letter, side, height) }
            for (a in areas) assertEquals(a.letter, model.pick(areas, (a.left + a.right) / 2, (a.top + a.bottom) / 2)?.letter)
        }
    }

    @Test fun learnsFingerThatFallsToTheLeftAndUp() {
        val random = java.util.Random(1)
        fun tap(a: KeyArea): Pair<Float, Float> = // up to the side by 25%, up by 20%, with spread
            (-0.25f + random.nextGaussian().toFloat() * 0.2f) to (-0.2f + random.nextGaussian().toFloat() * 0.18f)
        fun misses(model: TouchModel) = (0 until 4000).count {
            val a = areas[Random(it).nextInt(areas.size)]
            val (x, y) = tap(a)
            val px = (a.left + a.right) / 2 + (x * if (a.letter == ' ') 0f else 100f).toInt()
            model.pick(areas, px, (a.top + a.bottom) / 2 + (y * 150).toInt())?.letter != a.letter
        }
        val model = TouchModel()
        val before = misses(model)
        for (c in "hoje vou fazer um bolo de queijoquando chegar me avisa por favordeixa comigo que eu levo tudo") {
            val (x, y) = tap(area(c))
            model.add(c, x, y, 2f)
        }
        val after = misses(model)
        println("misses: $before -> $after")
        assertTrue(after < before * 0.6, "$before -> $after")
        assertTrue(misses(TouchModel.fromJson(model.toJson())) < before * 0.6)
        assertTrue(!model.toJson().contains("hoje"))
    }

    @Test fun brokenStorageStartsAgain() {
        assertEquals(0, TouchModel.fromJson("{x").taps)
        assertEquals(0, TouchModel.fromJson("""{"a":"1 2"}""").taps)
        assertEquals(0, TouchModel.fromJson(null).taps)
    }

    private fun tap(c: Char) = Tap(c) { null }
    private fun List<Pair<Tap, Char>>.show() = joinToString(" ") { "${it.first.letter}>${it.second}" }

    @Test fun correctedWordTeachesTheNeighbor() {
        val trail = TapTrail()
        "desaricar".forEach { trail.type(tap(it)) }
        assertEquals("d>d e>e s>s a>a r>t i>i c>v a>a r>r", trail.finish("desaricar", "desativar").show())
    }

    @Test fun accentsAreNoMiss() {
        val trail = TapTrail()
        "nao".forEach { trail.type(tap(it)) }
        assertEquals("n>n a>a o>o", trail.finish("Nao", "Não").show())
        "voce".forEach { trail.type(tap(it)) }
        assertEquals("v>v o>o c>c e>e", trail.finish("voce", "você").show())
    }

    @Test fun erasedAndRewrittenLetterTeaches() {
        val trail = TapTrail()
        "ru".forEach { trail.type(tap(it)) }
        repeat(2) { trail.erase() }
        "tu".forEach { trail.type(tap(it)) }
        assertEquals("r>t t>t u>u", trail.finish("tu", "tu").show())
    }

    @Test fun differentWordTeachesNothing() {
        val trail = TapTrail()
        "vc".forEach { trail.type(tap(it)) }
        assertEquals("", trail.finish("vc", "você").show())
        "abcd".forEach { trail.type(tap(it)) }
        assertEquals("", trail.finish("abcd", "zwxy").show())
    }

    @Test fun chatWordsStay() {
        val pt = java.util.Locale("pt", "BR")
        for ((typed, suggestion) in listOf("tbm" to "tem", "sla" to "ala", "mds" to "MDS", "xpto" to "XPTO", "kkkk" to "kk", "rsrs" to "resta",
                "hahaha" to "havia", "siiim" to "sim", "Vc" to "Vi"))
            assertTrue(ChatWords.keep(typed, suggestion, pt), typed)
        for ((typed, suggestion) in listOf("desaricar" to "desativar", "achanod" to "achando", "voxe" to "você", "maria" to "Maria", "errivmuito" to "escrevi", "ru" to "tu", "nibank" to "Nubank"))
            assertTrue(!ChatWords.keep(typed, suggestion, pt), typed)
        assertTrue(!ChatWords.keep("tbm", "tem", java.util.Locale.ENGLISH))
    }

    private val words = NextWords(java.io.File("src/main/assets/next_words_pt.txt").readLines().asSequence())

    @Test fun knowsWhatFollows() {
        assertEquals("bem", words.after("Tudo").first().first)
        assertEquals("dia", words.after("bom").first().first)
        assertTrue(words.after("carteira").isNotEmpty())
        assertEquals(words.after("você"), words.after("vc"))
        assertTrue(words.after("xqzwk").isEmpty())
        assertEquals(null, NextWords.mix("xqzwk", null, emptyList(), emptyList()))
    }

    @Test fun theSentenceAndThePersonCount() {
        fun after(previous: String, word: String, personal: List<String> = emptyList()) =
            NextWords.mix(word, letters.after(word), words.after(previous), personal)!!
        assertTrue(after("bom", "")['d']!! < letters.after("")!!['d']!!)
        assertTrue(after("bom", "di")['a']!! <= 1)
        // a learned name that no list knows
        assertTrue('x' !in after("bom", "ur") && after("bom", "ur", listOf("urxal"))['x']!! <= 2)
    }

    @Test fun exerciseNeverBlocksOtherApps() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        TouchLearner.startExercise("oi")
        assertTrue(TouchLearner.onTap(context, context.packageName, null, 'a'.code, 1, 1))
        assertTrue(!TouchLearner.onTap(context, "com.whatsapp", null, 'a'.code, 1, 1))
        assertEquals(null, TouchLearner.exercise)
    }

    private val letters = NextLetters(java.io.File("src/main/assets/next_letters_pt.txt").readLines().asSequence())

    @Test fun expectsTheLettersThatFit() {
        val afterAm = letters.after("am")!!
        assertTrue(afterAm['i']!! <= 2 && afterAm['o']!! <= 2 && 'l' !in afterAm && (afterAm['u'] ?: 9) > 4, "$afterAm")
        // a tap a bit over the edge between u and i
        val edge = area('i').left - 7; val y = (area('i').top + area('i').bottom) / 2
        assertEquals('i', TouchModel().pick(areas, edge, y, afterAm)?.letter)
        assertEquals('u', TouchModel().pick(areas, edge, y)?.letter)
        assertEquals(letters.after("voce"), letters.after("Você"))
        assertEquals(null, letters.after("xqzwk"))
    }

    @Test fun expectingNeverChangesTheMiddle() {
        for (word in listOf("", "am", "escrev", "q", "tb")) for (a in areas)
            assertEquals(a.letter, TouchModel().pick(areas, (a.left + a.right) / 2, (a.top + a.bottom) / 2, letters.after(word))?.letter)
    }

    @Test fun expectingAvoidsMisses() {
        val random = java.util.Random(7)
        val text = ("oi tudo bem amigo eu queria saber se tu vai no aniversario amanha porque ainda nao sei se consigo ir " +
            "acho que vou chegar tarde do trabalho mas te aviso quando sair qualquer coisa a gente marca outro dia " +
            "vc viu o que aconteceu ontem fiquei chocada ne tbm to cansada kkkk blz ate mais ")
        val model = TouchModel()
        var plain = 0; var helped = 0; var sentence = 0; var spoiled = 0
        repeat(40) {
            var word = ""; var previous = NextWords.START
            for (c in text) {
                val a = area(c)
                val x = (a.left + a.right) / 2 + (random.nextGaussian() * 27).toInt()
                val y = (a.top + a.bottom) / 2 + (random.nextGaussian() * 38).toInt()
                val before = model.pick(areas, x, y)?.letter == c
                val next = letters.after(word)
                if (!before) plain++
                if (model.pick(areas, x, y, next)?.letter != c) helped++
                if (model.pick(areas, x, y, NextWords.mix(word, next, words.after(previous), emptyList()))?.letter != c) {
                    sentence++
                    if (before) spoiled++
                }
                if (c == ' ') { previous = word; word = "" } else word += c
            }
        }
        println("expect: $plain -> $helped -> $sentence, spoiled $spoiled of ${text.length * 40}")
        assertTrue(sentence < helped, "$helped -> $sentence")
        assertTrue(helped < plain * 0.75, "$plain -> $helped")
    }
}
