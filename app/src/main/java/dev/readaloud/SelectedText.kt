package dev.readaloud

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay

/**
 * Finds the text selected in the app in front, for [ReadScreenService]. Looks only when asked, and
 * only for a selection: nothing else in the windows is kept.
 */
class SelectedText(private val service: AccessibilityService) {
    private val speak = service.getString(R.string.read_selection)
    private val copy = service.getString(android.R.string.copy)

    /**
     * Presses "Speak" in Android's menu for selected text, behind the three dots if need be. That
     * gives the exact text, also in web pages. False if there is no such menu on the screen.
     */
    suspend fun speakFromMenu(): Boolean {
        val items = menuItems()
        items.firstOrNull { it.label == speak }?.let { return it.press() }
        // With only a cursor, the menu has Paste but no Copy.
        if (items.none { it.label == copy }) return false
        val more = inMenu(MORE).firstOrNull() ?: return false
        if (!more.press()) return false
        repeat(STEPS) {
            delay(STEP_MS)
            val now = menuItems()
            now.firstOrNull { it.label == speak }?.let { return it.press() }
            // A long list: the entry may be further down.
            if (now.isNotEmpty()) now.last().scrollOn()
        }
        inMenu(MORE).firstOrNull()?.press() // close it again
        return false
    }

    /** The selection as the app reports it, for apps with a menu of their own. Never a password. */
    fun reported(): String? {
        val found = mutableListOf<String>()
        var left = MAX_NODES

        fun look(node: AccessibilityNodeInfo) {
            if (left-- <= 0) return
            node.selection()?.let(found::add)
            for (i in 0 until node.childCount) node.getChild(i)?.let(::look)
        }
        service.rootInActiveWindow?.let(::look)
        return found.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun AccessibilityNodeInfo.selection(): String? {
        val all = text ?: return null
        val from = minOf(textSelectionStart, textSelectionEnd)
        val to = maxOf(textSelectionStart, textSelectionEnd)
        return if (isPassword || isShowingHintText || from < 0 || from == to || to > all.length) {
            null
        } else {
            all.substring(from, to)
        }
    }

    private fun menuItems() = inMenu(ITEM)

    /** Views of Android's own menu, by name, so that no button of the app is ever pressed. */
    private fun inMenu(id: String): List<AccessibilityNodeInfo> = service.windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .mapNotNull { it.root }
        .flatMap { it.findAccessibilityNodeInfosByViewId(id) }
        .filter { it.isVisibleToUser }

    private val AccessibilityNodeInfo.label get() = text?.toString()

    private fun AccessibilityNodeInfo.press(): Boolean = generateSequence(this) { it.parent }
        .firstOrNull { it.isClickable }
        ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    private fun AccessibilityNodeInfo.scrollOn() {
        generateSequence(this) { it.parent }
            .firstOrNull { it.isScrollable }
            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    private companion object {
        const val ITEM = "android:id/floating_toolbar_menu_item_text"
        const val MORE = "android:id/overflow"
        const val STEPS = 10
        const val STEP_MS = 150L
        const val MAX_NODES = 3_000
    }
}
