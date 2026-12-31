// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.utils.dpToPx

/** Something shown in place of the letters. */
abstract class KeyboardPanel(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    protected lateinit var ime: LatinIME
    private lateinit var keyboard: View

    protected abstract fun onShown()
    protected abstract fun onGone()

    fun toggle(ime: LatinIME, keyboard: View) {
        if (isVisible) hide() else show(ime, keyboard)
    }

    protected fun show(ime: LatinIME, keyboard: View) {
        this.ime = ime
        this.keyboard = keyboard
        // the emoji and clipboard views have their own strip, so the letters are always the ones being replaced
        layoutParams = layoutParams.apply { height = keyboard.height }
        // the letters keep the space of the system buttons free with it
        setPadding(0, 0, 0, keyboard.paddingBottom)
        keyboard.isVisible = false
        isVisible = true
        onShown()
    }

    fun hide() {
        if (!isVisible) return
        dismiss()
        keyboard.isVisible = true
    }

    /** for when something else decides what is shown instead */
    fun dismiss() {
        if (!isVisible) return
        isVisible = false
        onGone()
    }

    protected fun LayoutParams.margins() = apply { setMargins(6.dpToPx(resources), 4.dpToPx(resources), 6.dpToPx(resources), 4.dpToPx(resources)) }

    protected fun text(text: String, size: Float) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        textSize = size
        setTextColor(0xFFEFE3FF.toInt())
        setPadding(24.dpToPx(resources), 0, 24.dpToPx(resources), 0)
    }

    protected fun button(label: String, onClick: () -> Unit) = text(label, 14f).apply {
        background = GradientDrawable().apply {
            setColor(0xFF33204D.toInt())
            cornerRadius = 100.dpToPx(resources).toFloat()
        }
        setPadding(8.dpToPx(resources), 0, 8.dpToPx(resources), 0)
        setOnClickListener { onClick() }
    }
}
