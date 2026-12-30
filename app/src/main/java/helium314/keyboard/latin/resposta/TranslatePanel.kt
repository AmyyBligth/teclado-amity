// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.isVisible
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.dpToPx

/** Translates what the user typed, or shows a copied message in Portuguese. */
class TranslatePanel(context: Context, attrs: AttributeSet?) : KeyboardPanel(context, attrs) {
    private val title = text("", 14f)
    private val languages = LinearLayout(context).apply { orientation = VERTICAL }
    private val result = text("", 16f).apply {
        gravity = Gravity.START
        setPadding(16.dpToPx(resources), 8.dpToPx(resources), 16.dpToPx(resources), 8.dpToPx(resources))
    }
    private val scroll = ScrollView(context).apply { addView(result) }

    init {
        orientation = VERTICAL
        // the last one, Portuguese, is for reading and not for writing
        (Language.entries - Language.PORTUGUESE).chunked(3).forEach { row ->
            languages.addView(LinearLayout(context).apply {
                row.forEach { language ->
                    addView(button(language.label) {
                        hide()
                        ime.replyController.translateField(language)
                    }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins())
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, 48.dpToPx(resources)))
        }
        val bottom = LinearLayout(context).apply {
            addView(button(context.getString(R.string.stickers_back)) { hide() }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).margins())
            addView(button(context.getString(R.string.translate_copied)) { translateCopied() }, LayoutParams(0, LayoutParams.MATCH_PARENT, 3f).margins())
        }
        addView(title, LayoutParams(LayoutParams.MATCH_PARENT, 36.dpToPx(resources)))
        addView(languages, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(bottom, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 48.dpToPx(resources)))
    }

    override fun onShown() = show(null)

    override fun onGone() {
        ime.replyController.cancelReading()
        result.text = ""
    }

    private fun show(translation: String?) {
        title.setText(if (translation == null) R.string.translate_written else R.string.translate_result)
        languages.isVisible = translation == null
        scroll.isVisible = translation != null
        result.text = translation.orEmpty()
        scroll.scrollTo(0, 0)
    }

    private fun translateCopied() {
        val started = ime.replyController.translateCopied { translation -> if (isVisible) show(translation) }
        if (started) show(context.getString(R.string.translate_working))
    }
}
