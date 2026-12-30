package dev.readaloud

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.res.Resources
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay

/**
 * Finds the text selected in the app in front, for [ReadScreenService]. Looks only when asked, and
 * only for a selection: nothing else in the windows is kept.
 */
class SelectedText(private val service: AccessibilityService) {
    private val speak = service.getString(R.string.read_selection)
    private val open = system("floating_toolbar_open_overflow_description", "More options")
    private val close = system("floating_toolbar_close_overflow_description", "Close overflow")

    /** What tells Android's menu from other small windows. */
    private val signs = setOf(service.getString(android.R.string.copy), open, close)

    /**
     * Presses "Speak" in Android's menu for selected text, behind the three dots if need be. That
     * gives the exact text, also in web pages. False if there is no such menu on the screen.
     */
    suspend fun speakFromMenu(): Boolean {
        var opened = false
        repeat(STEPS) {
            val menu = menu()
            menu.firstOrNull { speak in it.labels }?.let { return it.press() }
            when {
                // It can be away for a moment, such as while the page moves.
                menu.isEmpty() -> if (!opened && it >= STEPS_WITHOUT_MENU) return false

                !opened -> {
                    opened = menu.firstOrNull { node -> open in node.labels }?.press() ?: false
                    if (!opened) return false
                }

                // A long list: the entry may be further down.
                else -> menu.firstOrNull { node -> node.isScrollable }
                    ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            delay(STEP_MS)
        }
        menu().firstOrNull { close in it.labels }?.press()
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

    /**
     * Everything in Android's menu; empty if it isn't there. Android 17 draws it in another process,
     * inside a surface of the app's window. Searching a window by view name doesn't look in there;
     * going through the views does. System windows are left out: the one with Android's floating
     * accessibility button has a "More options" too.
     */
    private fun menu(): List<AccessibilityNodeInfo> = service.windows
        .filter { !it.isActive && it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .mapNotNull { it.root }
        .filter { it.packageName != service.packageName }
        .map { views(it) }
        .firstOrNull { views -> views.any { view -> view.labels.any(signs::contains) } }
        .orEmpty()

    private fun views(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val found = mutableListOf(root)
        var next = 0
        while (next < found.size && found.size < MAX_MENU_NODES) {
            val view = found[next++]
            for (i in 0 until view.childCount) view.getChild(i)?.let(found::add)
        }
        return found
    }

    private val AccessibilityNodeInfo.labels get() = listOfNotNull(text?.toString(), contentDescription?.toString())

    private fun AccessibilityNodeInfo.press(): Boolean = generateSequence(this) { it.parent }
        .firstOrNull { it.isClickable }
        ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    /** Android's own words, in the phone's language. They have no public name. */
    @SuppressLint("DiscouragedApi")
    private fun system(name: String, otherwise: String): String = with(Resources.getSystem()) {
        getIdentifier(name, "string", "android").takeIf { it != 0 }?.let(::getString) ?: otherwise
    }

    private companion object {
        const val STEPS = 12
        const val STEPS_WITHOUT_MENU = 3
        const val STEP_MS = 150L
        const val MAX_NODES = 3_000
        const val MAX_MENU_NODES = 200
    }
}
