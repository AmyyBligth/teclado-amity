// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import androidx.core.content.edit
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.checkVersionUpgrade
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class AtualizacaoAjustesTest {
    private val context = Robolectric.setupService(LatinIME::class.java)
    private val prefs = context.prefs()
    private fun upgradeFrom(version: Int) {
        prefs.edit { putInt(Settings.PREF_VERSION_CODE, version) }
        checkVersionUpgrade(context)
    }

    @Test fun wrongGapsGoAwayAndOwnSettingsStay() {
        prefs.edit {
            clear()
            putFloat("key_gap_scale_false_false", 1.75f)
            putFloat("key_gap_scale_true_false", 0.8f)
            putFloat("keyboard_height_scale_false_false", 1.35f)
            putString("pinned_toolbar_keys", "x")
        }
        upgradeFrom(8)
        assertEquals(false, prefs.contains("key_gap_scale_false_false"))
        assertEquals(0.8f, prefs.getFloat("key_gap_scale_true_false", 0f))
        assertEquals(1.35f, prefs.getFloat("keyboard_height_scale_false_false", 0f))
    }

    @Test fun laterUpdatesChangeNoGaps() {
        prefs.edit { clear(); putFloat("key_gap_scale_false_false", 1.75f) }
        upgradeFrom(10) // any version but the current one
        assertEquals(1.75f, prefs.getFloat("key_gap_scale_false_false", 0f))
        prefs.edit { clear() }
        upgradeFrom(10)
        assertEquals(false, prefs.contains("key_gap_scale_false_false"))
    }
}
