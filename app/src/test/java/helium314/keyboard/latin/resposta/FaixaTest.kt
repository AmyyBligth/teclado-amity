// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import kotlin.test.Test
import kotlin.test.assertEquals

class FaixaTest {
    @Test fun stripWithoutButtonsIsUsed() = assertEquals(34, BottomSpace.bottom(135, 135, 135, false, 34))
    @Test fun systemButtonsKeepTheirPlace() = assertEquals(135, BottomSpace.bottom(135, 135, 135, true, 34))
    @Test fun threeButtonBarKeepsItsPlace() = assertEquals(135, BottomSpace.bottom(135, 0, 135, false, 34))
    @Test fun gestureBarOnly() = assertEquals(34, BottomSpace.bottom(45, 0, 0, false, 34))
    @Test fun nothingToAvoid() = assertEquals(0, BottomSpace.bottom(0, 0, 0, false, 34))
}
