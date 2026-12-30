// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.dpToPx

/** Mode switch and "Responder", shown where the suggestions go while there is nothing to suggest. */
class ReplyBar(context: Context, private val controller: () -> ReplyController?) : LinearLayout(context) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipToPadding = false
    }

    fun update() {
        removeAllViews()
        val c = controller() ?: return
        if (c.hasReply && !c.isWorking) {
            addView(chip(context.getString(R.string.resposta_undo), SOFT, LIGHT) { c.undo() }, params(0f))
            if (!c.canReplyAgain) return // a translation
            addView(chip(context.getString(c.mode.label), SOFT, LIGHT) { c.mode = c.mode.other(); update() }.apply {
                contentDescription = context.getString(R.string.resposta_mode_description, context.getString(c.mode.label))
            }, params(0f))
            addView(chip(context.getString(R.string.resposta_again), STRONG, DARK, true) { c.reply() }, params(1f))
            return
        }
        val switch = LinearLayout(context).apply { background = pill(SOFT) }
        ReplyMode.entries.forEach { mode ->
            val selected = mode == c.mode
            switch.addView(chip(context.getString(mode.label), if (selected) LIGHT else 0, if (selected) DARK else LIGHT, selected) {
                c.mode = mode
                update()
            }.apply { isSelected = selected }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        addView(switch, params(0f))
        val label = if (c.isWorking) R.string.resposta_working else R.string.resposta_reply
        addView(chip(context.getString(label), STRONG, DARK, true) { c.reply() }.apply { isEnabled = !c.isWorking }, params(1f))
    }

    private fun params(weight: Float) =
        LayoutParams(if (weight > 0) 0 else LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, weight).apply {
            val v = 4.dpToPx(resources)
            setMargins(3.dpToPx(resources), v, 3.dpToPx(resources), v)
        }

    private fun pill(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = 100.dpToPx(resources).toFloat()
    }

    private fun chip(text: String, fill: Int, textColor: Int, bold: Boolean = false, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        maxLines = 1
        setTextColor(textColor)
        // fixed size: a large system font must not push "Responder" off the bar
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(11.dpToPx(resources), 0, 11.dpToPx(resources), 0)
        background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), pill(fill), pill(-1))
        setOnClickListener {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
            onClick()
        }
    }

    companion object {
        private const val STRONG = 0xFFA35CF5.toInt()
        private const val SOFT = 0xFF33204D.toInt()
        private const val LIGHT = 0xFFEFE3FF.toInt()
        private const val DARK = 0xFF160428.toInt()
    }
}
