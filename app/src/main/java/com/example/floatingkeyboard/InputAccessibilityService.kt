package com.example.floatingkeyboard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Optional helper. It never reads or stores anything; it only:
 *  1. Inserts text typed in the floating panel into the text field that has input focus in another app.
 *  2. Focuses the first visible editable field of the current app (so the normal keyboard opens there).
 * Both only work in apps that expose standard accessible text fields. Most games do not.
 */
class InputAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: InputAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally empty: this service does not observe user activity.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    /** Root nodes of other apps' windows (never our own overlay). */
    private fun otherAppRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        for (w in windows) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = w.root ?: continue
            if (root.packageName?.toString() == packageName) continue
            result.add(root)
        }
        if (result.isEmpty()) {
            val active = rootInActiveWindow
            if (active != null && active.packageName?.toString() != packageName) {
                result.add(active)
            }
        }
        return result
    }

    /** Appends [text] to the text field that currently has input focus in another app. */
    fun injectText(text: CharSequence): Boolean {
        for (root in otherAppRoots()) {
            val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: continue
            if (!node.isEditable) continue
            val existing = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    existing + text
                )
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true
        }
        return false
    }

    /** Focuses and taps the first visible editable field so the app opens the keyboard itself. */
    fun focusFirstEditable(): Boolean {
        for (root in otherAppRoots()) {
            val node = findEditable(root, 0) ?: continue
            val focused = node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (focused || clicked) return true
        }
        return false
    }

    private fun findEditable(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 40) return null
        if (node.isEditable && node.isEnabled && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val found = findEditable(node.getChild(i), depth + 1)
            if (found != null) return found
        }
        return null
    }
}
