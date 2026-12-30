// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

/**
 * Keyboards are not told when a message is sent. Chat apps empty the field on send, so a field that
 * goes from text to empty without the user deleting counts as sent.
 */
class SentMessageDetector(private val onSent: (String) -> Unit) {
    private var lastText = ""
    private var userRemovedText = false

    fun onNewField() {
        lastText = ""
        userRemovedText = false
    }

    /** a delete, cut or undo: the next empty field was made by the user, not by sending */
    fun onUserRemovesText() {
        userRemovedText = true
    }

    /** any other key: text removed from now on was not removed by the earlier delete */
    fun onUserTypes() {
        userRemovedText = false
    }

    fun onText(text: String) {
        val previous = lastText
        lastText = text
        if (text.length > previous.length) userRemovedText = false
        if (text.isNotEmpty()) return
        if (previous.isNotBlank() && !userRemovedText) onSent(previous)
        userRemovedText = false
    }
}
