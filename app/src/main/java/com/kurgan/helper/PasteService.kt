package com.kurgan.helper

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Вставляет команду в сфокусированное поле ввода другого приложения (чат игры).
 * Если поле сейчас не в фокусе — ждёт до 20 секунд и вставляет, как только игрок откроет чат.
 */
class PasteService : AccessibilityService() {

    companion object {
        @Volatile private var inst: PasteService? = null

        fun enabled() = inst != null

        fun insertOrQueue(text: String): Boolean {
            val s = inst ?: return false
            if (s.put(text)) return true
            s.pending = text
            s.until = System.currentTimeMillis() + 20_000
            return false
        }
    }

    private var pending: String? = null
    private var until = 0L

    override fun onServiceConnected() { inst = this }

    override fun onUnbind(intent: Intent?): Boolean {
        inst = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val p = pending ?: return
        if (System.currentTimeMillis() > until) { pending = null; return }
        if (e == null || e.packageName == packageName) return
        try {
            if (put(p)) pending = null
        } catch (ex: Exception) {
        }
    }

    private fun put(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val n = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!n.isEditable || n.packageName == packageName) return false
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("cmd", text))
        if (n.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return true
        val old = if (n.isShowingHintText) "" else n.text?.toString() ?: ""
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, old + text)
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
