// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import androidx.core.content.edit
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ReplyMode(val label: Int) {
    PROXIMOS(R.string.resposta_mode_close), CLIENTES(R.string.resposta_mode_clients)
}

class ReplyController(private val ime: LatinIME) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var job: Job? = null
    private var readingJob: Job? = null

    private var textBeforeReply: String? = null
    private var insertedReply: String? = null
    private var isTranslation = false
    private var translatedField = false // what is sent from here is not how the user writes
    private var lastFieldText = ""
    private var field: EditorInfo? = null

    private val detector = SentMessageDetector { text ->
        // an untouched reply is the machine's writing, not the user's
        if (mayLearn() && text.trim() != insertedReply?.trim() && !translatedField)
            WritingMemory.add(ime, text, mode, insertedReply?.takeUnless { isTranslation })
        if (mayKeepConversation()) keepConversation(text)
        forgetReply()
        replies = null
    }

    val isWorking get() = job?.isActive == true
    val hasReply get() = insertedReply != null
    val hasTranslation get() = hasReply && isTranslation

    var mode: ReplyMode
        get() = ReplyMode.entries.firstOrNull { it.name == ime.prefs().getString(PREF_MODE, null) } ?: ReplyMode.PROXIMOS
        set(value) {
            ime.prefs().edit { putString(PREF_MODE, value.name) }
            replies = null // written for the other mode
            KeyboardSwitcher.getInstance().hideReplyPanel()
        }

    /** what the user can choose from, dropped after a while because the chat goes on */
    var replies: Replies? = null
        get() = field?.takeIf { SystemClock.elapsedRealtime() - repliesTime < MAX_REPLIES_AGE }
        private set(value) {
            field = value
            repliesTime = SystemClock.elapsedRealtime()
        }
    private var repliesTime = 0L

    /** the bar is shown in an empty field, or right after a reply was inserted and not yet edited */
    val shouldShowBar get() = isAllowedField() && (lastFieldText.isEmpty() || isWorking || lastFieldText == insertedReply)

    private fun isAllowedField(): Boolean {
        val attributes = Settings.getValues().mInputAttributes
        return !attributes.mIsPasswordField && attributes.mInputType and EditorInfo.TYPE_MASK_CLASS == EditorInfo.TYPE_CLASS_TEXT
    }

    /** @param again whether the replies already shown are not what the user wants */
    fun reply(again: Boolean = false) {
        if (isWorking || !isAllowedField()) return
        val previous = if (again) replies?.list?.map { it.text }.orEmpty() else emptyList()
        val app = field?.packageName
        if (app == null || !mayRead(app)) {
            val received = copiedText() ?: return
            return work({ AiWriter.reply(ime, received, mode, previous) }, ::offer)
        }
        work({
            val screen = withContext(Dispatchers.Default) { ScreenReader.read(app) }
            val copied = freshCopy()
            when {
                screen != null && screen.lines.isNotEmpty() -> {
                    val earlier = withContext(Dispatchers.IO) { ConversationMemory.earlierToSend(ime, app, screen.contact, screen.lines) }
                    // something copied elsewhere has nothing to do with this chat
                    val picked = copied?.takeIf { text -> screen.lines.any { text in it.text } }
                    AiWriter.replyToConversation(ime, screen, earlier, picked, mode, previous)
                }
                copied != null -> AiWriter.reply(ime, copied, mode, previous)
                else -> {
                    toast(R.string.screen_not_read)
                    null
                }
            }
        }, ::offer)
    }

    private fun offer(found: Replies) {
        replies = found
        showReplies()
    }

    fun showReplies() {
        val found = replies ?: return reply()
        KeyboardSwitcher.getInstance().showReplyPanel(found)
    }

    fun choose(reply: Reply) {
        KeyboardSwitcher.getInstance().hideReplyPanel()
        insert(reply.text, false)
        refreshBar()
    }

    /** the user went back to the letters */
    fun onRepliesClosed() {
        if (!hasReply) replies = null
        refreshBar()
    }

    private fun mayRead(app: String) = ScreenReader.isOn && !BlockedApps.isBlocked(ime, app)

    /** an old copy is probably not the message to answer */
    private fun freshCopy(): String? {
        val history = ime.clipboardHistoryManager
        if (history.isPrimaryClipSensitive() || history.primaryClipAge() > MAX_COPY_AGE) return null
        return history.getPrimaryClipIfText()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun mayKeepConversation() = !Settings.getValues().mIncognitoModeEnabled && ConversationMemory.isEnabled(ime)
        && field?.packageName?.let(::mayRead) == true

    /** the sent message must show up in the chat: this proves it was sent, and that it is still the same chat */
    private fun keepConversation(sent: String) {
        val app = field?.packageName ?: return
        val start = sent.trim().take(80)
        scope.launch {
            for (wait in SENT_DELAYS) {
                delay(wait)
                val screen = withContext(Dispatchers.Default) { ScreenReader.read(app) } ?: continue
                val contact = screen.contact ?: continue
                val isThere = screen.lines.any { start in it.text && (it.who == Speaker.ME || it.who == Speaker.UNKNOWN && app in WritingMemory.CHAT_APPS) }
                if (!isThere) continue
                withContext(Dispatchers.IO) { ConversationMemory.add(ime, app, contact, screen.lines) }
                break
            }
        }
    }

    fun translateField(target: Language) {
        if (isWorking || !isAllowedField()) return
        val text = readField()?.trim()
        if (text.isNullOrEmpty()) return toast(R.string.translate_write_first)
        work({ AiWriter.translate(ime, text, target) }) { insert(it, true) }
    }

    /** @return whether a translation was started, [onResult] gets it, or what went wrong */
    fun translateCopied(onResult: (String) -> Unit): Boolean {
        if (readingJob?.isActive == true) return false
        val text = copiedText() ?: return false
        if (!hasKeyOrAsk()) return false
        readingJob = scope.launch {
            val result = try {
                AiWriter.translate(ime, text, Language.PORTUGUESE)
            } catch (e: AiException) {
                ime.getString(e.problem.message)
            }
            onResult(result)
        }
        return true
    }

    fun cancelReading() {
        readingJob?.cancel()
    }

    private fun copiedText(): String? {
        val text = ime.clipboardHistoryManager.getPrimaryClipIfText()?.trim()
        if (text.isNullOrEmpty()) toast(R.string.resposta_copy_first)
        else if (ime.clipboardHistoryManager.isPrimaryClipSensitive()) toast(R.string.resposta_sensitive)
        else return text
        return null
    }

    private fun hasKeyOrAsk(): Boolean {
        if (ApiKeyStore.hasKey(ime)) return true
        toast(AiProblem.NO_KEY.message)
        ime.launchAiSettings()
        return false
    }

    private fun <T : Any> work(ask: suspend () -> T?, onResult: (T) -> Unit) {
        if (!hasKeyOrAsk()) return
        val target = field
        val textAtStart = readField() ?: ""
        job = scope.launch {
            val result = try {
                ask() ?: return@launch
            } catch (e: AiException) {
                toast(e.problem.message)
                return@launch
            }
            // the user may have moved to another chat or gone on typing while waiting
            if (field !== target || (readField() ?: "") != textAtStart) return@launch
            onResult(result)
        }.also { it.invokeOnCompletion { handler.post { refreshBar(); KeyboardSwitcher.getInstance().updateReplyPanel() } } }
        ime.showReplyBar()
    }

    private fun insert(text: String, translation: Boolean) {
        if (insertedReply == null) textBeforeReply = readField() ?: ""
        insertedReply = text
        isTranslation = translation
        if (translation) translatedField = true
        replaceField(text)
        if (!translation) selectGap(text)
    }

    fun undo() {
        val previous = textBeforeReply ?: return
        forgetReply()
        translatedField = false
        detector.onUserRemovesText()
        replaceField(previous)
        refreshBar()
    }

    /** the first [gap] is selected, so typing fills it */
    private fun selectGap(text: String) {
        val gap = GAP.find(text) ?: return
        ime.currentInputConnection?.setSelection(gap.range.first, gap.range.last + 1)
    }

    private fun forgetReply() {
        insertedReply = null
        textBeforeReply = null
        isTranslation = false
    }

    private fun readField(): String? =
        ime.currentInputConnection?.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = MAX_FIELD }, 0)?.text?.toString()

    private fun replaceField(text: String) {
        val connection = ime.currentInputConnection ?: return
        val length = readField()?.length ?: 0
        connection.beginBatchEdit()
        connection.finishComposingText()
        connection.setSelection(0, length)
        connection.commitText(text, 1)
        connection.endBatchEdit()
        lastFieldText = text
        detector.onText(text)
    }

    // called by LatinIME

    fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        val sameField = restarting && field?.packageName == editorInfo?.packageName && field?.fieldId == editorInfo?.fieldId
        field = editorInfo
        if (!sameField) {
            job?.cancel()
            forgetReply()
            replies = null
            translatedField = false
            detector.onNewField()
            lastFieldText = ""
        }
        scheduleCheck()
    }

    fun onFinishInputView() {
        handler.removeCallbacks(checkField)
        job?.cancel()
        cancelReading()
    }

    fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        job?.cancel()
    }

    fun onKey(isRemoval: Boolean) = if (isRemoval) detector.onUserRemovesText() else detector.onUserTypes()

    fun onUpdateSelection() = scheduleCheck()

    private fun scheduleCheck() {
        handler.removeCallbacks(checkField)
        handler.postDelayed(checkField, CHECK_DELAY)
    }

    private val checkField = Runnable {
        if (!isAllowedField()) return@Runnable
        val text = readField() ?: return@Runnable
        val wasShown = shouldShowBar
        val hadReply = hasReply
        lastFieldText = text
        if (mayLearn() || mayKeepConversation()) detector.onText(text)
        if (text.isEmpty()) {
            if (hadReply) replies = null // sent, or the user wants to start over
            forgetReply()
            translatedField = false
        }
        if (wasShown != shouldShowBar || hadReply != hasReply) refreshBar()
    }

    private fun mayLearn() = field?.packageName in WritingMemory.CHAT_APPS
        && !Settings.getValues().mIncognitoModeEnabled
        && WritingMemory.isEnabled(ime)

    /** off at once, but only the user can turn it on again, in the Android settings */
    fun toggleReading() {
        if (ScreenReader.isOn) {
            ScreenReader.turnOff()
            toast(R.string.screen_now_off)
            refreshBar()
        } else if (ScreenReader.wasOn(ime)) {
            ime.requestHideSelf(0)
            ScreenReader.openSettings(ime)
        } else ime.launchConversationSettings() // explains it first
    }

    private fun refreshBar() = ime.refreshReplyBar()

    private fun toast(message: Int) = KeyboardSwitcher.getInstance().showToast(ime.getString(message), true)

    companion object {
        private const val PREF_MODE = "resposta_mode"
        private const val CHECK_DELAY = 60L
        private const val MAX_REPLIES_AGE = 5 * 60_000L
        private const val MAX_COPY_AGE = 3 * 60_000L
        private val SENT_DELAYS = longArrayOf(700, 1500)
        private const val MAX_FIELD = 5000
        val GAP = Regex("\\[[^\\[\\]\\n]{1,40}]")
    }
}
