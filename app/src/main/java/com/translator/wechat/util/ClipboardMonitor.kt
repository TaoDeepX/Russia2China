package com.translator.wechat.util

import android.content.ClipboardManager
import android.content.Context

class ClipboardMonitor(private val context: Context) {

    private var clipboardManager: ClipboardManager? = null
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var callback: ((String) -> Unit)? = null

    fun start(onClipboardChanged: (String) -> Unit) {
        callback = onClipboardChanged
        clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        listener = ClipboardManager.OnPrimaryClipChangedListener {
            val clip = clipboardManager?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0).coerceToText(context).toString()
                if (text.isNotBlank()) {
                    val language = LanguageDetector.detectLanguage(text)
                    if (language == Language.RUSSIAN || language == Language.CHINESE) {
                        callback?.invoke(text)
                    }
                }
            }
        }
        clipboardManager?.addPrimaryClipChangedListener(listener)
    }

    fun stop() {
        listener?.let { clipboardManager?.removePrimaryClipChangedListener(it) }
        listener = null
        callback = null
    }

    fun getCurrentClipText(): String? {
        val clip = clipboardManager?.primaryClip
        return if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context).toString()
        } else null
    }
}
