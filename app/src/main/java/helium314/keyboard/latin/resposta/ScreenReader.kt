// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.provider.Settings
import androidx.core.content.edit
import androidx.core.os.bundleOf
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs

/**
 * Lets the keyboard read the conversation on the screen. It asks for no events, so Android tells it nothing
 * on its own: the screen is only looked at in [read], when the user taps "Responder" or has sent a message.
 */
class ScreenReader : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        prefs().edit { putBoolean(PREF_WAS_ON, true) }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }

    override fun onInterrupt() { }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** slow, not for the main thread */
    private fun readApp(packageName: String): ScreenConversation? {
        // without events nothing else drops old content
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
        val root = findRoot(packageName) ?: return null
        val window = Rect().also(root::getBoundsInScreen)
        val nodes = mutableListOf<Node>()
        if (!collect(root, null, nodes, 0)) return null
        // messages are above the field that is being written in
        val fieldTop = nodes.filter { it.isEditable && it.isFocused }.maxOfOrNull { it.bounds.top } ?: window.bottom
        val mainList = nodes.mapNotNull { it.list }.distinct().filter { it.top < fieldTop }.maxByOrNull { it.width() * it.height() }
        val texts = nodes.filter { !it.isEditable && it.text.isNotBlank() && it.bounds.top < fieldTop }.map {
            ScreenText(it.text, it.id, it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom, mainList != null && it.list == mainList)
        }
        return ScreenParser.parse(texts, window.left, window.top, window.right, window.bottom)
    }

    private fun findRoot(packageName: String): AccessibilityNodeInfo? {
        val roots = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.sortedByDescending { it.isFocused }.mapNotNull { it.root }
        return roots.firstOrNull { it.packageName?.toString() == packageName }
            ?: rootInActiveWindow?.takeIf { it.packageName?.toString() == packageName }
    }

    private class Node(val text: String, val id: String, val bounds: Rect, val list: Rect?, val isEditable: Boolean, val isFocused: Boolean)

    /** @return false if there is a password on the screen, then nothing of it may be used */
    private fun collect(node: AccessibilityNodeInfo, parentList: Rect?, found: MutableList<Node>, depth: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) node.refresh()
        if (node.isPassword) return false
        if (!node.isVisibleToUser || depth > MAX_DEPTH || found.size > MAX_NODES) return true
        val bounds = Rect().also(node::getBoundsInScreen)
        val type = node.className?.toString().orEmpty()
        val isList = node.isScrollable || type.endsWith("RecyclerView") || type.endsWith("ListView") || type.endsWith("ScrollView")
        val list = if (isList) bounds else parentList
        val isControl = type.endsWith("Button") || type.endsWith("ImageView") || type.endsWith("CheckBox") || type.endsWith("Switch")
        val text = when {
            isControl -> null
            !node.text.isNullOrBlank() -> node.text
            node.childCount == 0 -> node.contentDescription // some chats draw their messages themselves
            else -> null
        }
        found += Node(text?.toString().orEmpty(), node.viewIdResourceName?.substringAfter(":id/").orEmpty(), bounds, list, node.isEditable, node.isFocused)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (!collect(child, list, found, depth + 1)) return false
        }
        return true
    }

    companion object {
        private const val PREF_WAS_ON = "resposta_screen_was_on"
        private const val MAX_NODES = 1500
        private const val MAX_DEPTH = 60

        @Volatile private var instance: ScreenReader? = null

        /** whether the user turned it on in the Android settings */
        val isOn get() = instance != null

        /** whether the user has seen what it does and has turned it on before */
        fun wasOn(context: Context) = context.prefs().getBoolean(PREF_WAS_ON, false)

        fun openSettings(context: Context) {
            // not documented, but many phones scroll to the named service. The others ignore it.
            val name = ComponentName(context, ScreenReader::class.java).flattenToString()
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(":settings:fragment_args_key", name)
                .putExtra(":settings:show_fragment_args", bundleOf(":settings:fragment_args_key" to name))
            try {
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.w("ScreenReader", "no accessibility settings: ${e.javaClass.simpleName}")
            }
        }

        fun turnOff() {
            instance?.disableSelf()
            instance = null
        }

        /** @return null if the reader is off, a password is on the screen, or [packageName] is not there */
        fun read(packageName: String): ScreenConversation? = try {
            instance?.readApp(packageName)
        } catch (e: Exception) { // the screen may change at any moment
            Log.w("ScreenReader", "could not read the screen: ${e.javaClass.simpleName}")
            null
        }
    }
}
