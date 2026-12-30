// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.graphics.Insets
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ImageView
import androidx.annotation.RequiresApi
import helium314.keyboard.latin.utils.prefs

/**
 * With gesture navigation Android keeps a strip below the keyboard for its own hide and switch buttons, and keeps
 * it even when those buttons are turned off. Without buttons the keys may go down into it, except for the last
 * bit where the swipe for "home" starts.
 */
object BottomSpace {
    const val PREF_LIFT = "resposta_lift_app"
    private const val GESTURE_DP = 12

    /** for the settings, so a screenshot shows what this phone does */
    var measures = ""
        private set
    private var lastInsets = ""

    /**
     * Where the app has to end. Taken from the place on the screen and not from the summed heights: those are wrong
     * as soon as something moves the keyboard up inside its window, and then it covers the message field.
     */
    fun reportedTop(top: View, root: View, summed: Int, extraHeight: Int): Int {
        val location = IntArray(2)
        top.getLocationInWindow(location)
        val lift = (root.context.prefs().getFloat(PREF_LIFT, 0f) * root.resources.displayMetrics.density).toInt()
        measures = "$lastInsets topo ${location[1]} soma $summed janela ${root.rootView.height} teclado ${root.height}"
        return (location[1] - extraHeight - lift).coerceAtLeast(0)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun adjust(view: View, insets: WindowInsets): WindowInsets {
        val bars = insets.getInsets(WindowInsets.Type.systemBars())
        val caption = insets.getInsets(WindowInsets.Type.captionBar()).bottom
        val tappable = insets.getInsets(WindowInsets.Type.tappableElement()).bottom
        val bottom = bottom(bars.bottom, caption, tappable, hasSystemButtons(view.rootView),
            (GESTURE_DP * view.resources.displayMetrics.density).toInt())
        lastInsets = "barras ${bars.bottom} faixa $caption toque $tappable usado $bottom"
        if (bottom == bars.bottom) return insets
        val nav = insets.getInsets(WindowInsets.Type.navigationBars())
        return WindowInsets.Builder(insets)
            .setInsets(WindowInsets.Type.captionBar(), Insets.NONE)
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(nav.left, nav.top, nav.right, bottom))
            .build()
    }

    /** [caption] is the strip Android draws inside the keyboard window, which only exists with gesture navigation */
    fun bottom(bars: Int, caption: Int, tappable: Int, systemButtons: Boolean, gesture: Int): Int {
        val threeButtons = tappable > 0 && caption == 0
        return if (threeButtons || systemButtons) bars else minOf(bars, gesture)
    }

    /** Android adds its buttons next to our view, in a frame of its own */
    private fun hasSystemButtons(root: View): Boolean {
        val decor = root as? ViewGroup ?: return false
        return (0 until decor.childCount).map { decor.getChildAt(it) }
            .any { "NavigationBar" in it.javaClass.name && hasVisibleButton(it) }
    }

    private fun hasVisibleButton(view: View): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view is ImageView) return view.drawable != null && view.alpha > 0f
        return view is ViewGroup && (0 until view.childCount).any { hasVisibleButton(view.getChildAt(it)) }
    }
}
