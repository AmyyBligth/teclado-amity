// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.isVisible
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.dpToPx

/** The replies to choose from. A tap puts one in the text field, sending it stays with the user. */
class ReplyPanel(context: Context, attrs: AttributeSet?) : KeyboardPanel(context, attrs) {
    private val cards = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply { addView(cards) }
    private val again = button(context.getString(R.string.resposta_again)) {
        ime.replyController.reply(again = true)
        update()
    }

    init {
        orientation = VERTICAL
        val bottom = LinearLayout(context).apply {
            addView(button(context.getString(R.string.stickers_back)) {
                hide()
                ime.replyController.onRepliesClosed()
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins())
            addView(again, LayoutParams(0, LayoutParams.MATCH_PARENT, 3f).margins())
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, 48.dpToPx(resources)))
    }

    /** nothing happens if something else than the letters is shown, the bar still offers the replies */
    fun offer(ime: LatinIME, keyboard: View, replies: Replies) {
        if (!isVisible) {
            if (!keyboard.isVisible) return
            show(ime, keyboard)
        }
        cards.removeAllViews()
        replies.list.forEach { cards.addView(card(it), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).margins()) }
        scroll.scrollTo(0, 0)
        update()
    }

    fun update() {
        if (!isVisible) return
        val isWorking = ime.replyController.isWorking
        again.setText(if (isWorking) R.string.resposta_working else R.string.resposta_again)
        again.isEnabled = !isWorking
        cards.alpha = if (isWorking) 0.4f else 1f
    }

    override fun onShown() { }

    override fun onGone() = cards.removeAllViews()

    private fun card(reply: Reply) = LinearLayout(context).apply {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(0xFF33204D.toInt())
            cornerRadius = 14.dpToPx(resources).toFloat()
        }
        setPadding(0, 6.dpToPx(resources), 0, 8.dpToPx(resources))
        fun line(content: String, size: Float) = text(content, size).apply {
            gravity = Gravity.START
            setPadding(14.dpToPx(resources), 0, 14.dpToPx(resources), 0)
        }
        reply.tone?.let {
            addView(line(context.getString(it.label), 0f).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
                setTextColor(0xFFC79BFF.toInt())
                typeface = Typeface.DEFAULT_BOLD
            })
        }
        addView(line(reply.text, 16f))
        setOnClickListener { if (!ime.replyController.isWorking) ime.replyController.choose(reply) }
    }
}
