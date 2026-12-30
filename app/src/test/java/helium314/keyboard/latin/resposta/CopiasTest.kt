// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.app.Application
import helium314.keyboard.latin.database.ClipboardDao
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CopiasTest {
    @Test fun oldCopiesStayUpToTheLimitAndPinnedAlways() {
        val dao = ClipboardDao.getInstance(RuntimeEnvironment.getApplication())!!
        dao.insertNewEntry(1, true, "fixada", null, null, null)
        for (i in 2L..151L) dao.insertNewEntry(i, false, "copia $i", null, null, null)
        dao.clearOldClips(true)
        assertEquals(ClipboardDao.MAX_UNPINNED + 1, dao.count())
        val texts = dao.getAll().map { it.text }
        assertTrue("fixada" in texts && "copia 151" in texts && "copia 52" in texts && "copia 51" !in texts)
    }
}
