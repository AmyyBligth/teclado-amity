// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AtualizarTest {
    private val sum = "a".repeat(64)

    @Test fun versionIsRead() {
        val version = Updater.parse("""{"code":7,"name":"0.6","notes":"Coisa nova","file":"a-0.6.apk","size":10,"sha256":"${sum.uppercase()}"}""")
        assertEquals(listOf(7, "0.6", "Coisa nova", "a-0.6.apk", 10L, sum), listOf(version.code, version.name, version.notes, version.file, version.size, version.sha256))
    }

    @Test fun anythingElseIsRefused() {
        listOf("", "<html>", "[]", "{}", """{"code":7,"name":"0.6","notes":"","file":"../a.apk","size":10,"sha256":"$sum"}""",
            """{"code":7,"name":"0.6","notes":"","file":"a-0.6.apk","size":0,"sha256":"$sum"}""",
            """{"code":7,"name":"0.6","notes":"","file":"a-0.6.apk","size":10,"sha256":"x"}""",
            """{"code":"x","name":"0.6","notes":"","file":"a-0.6.apk","size":10,"sha256":"$sum"}""").forEach {
            assertFailsWith<IOException>(it) { Updater.parse(it) }
        }
    }
}
