package com.translator.wechat.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.translator.wechat.App
import com.translator.wechat.MainActivity
import com.translator.wechat.R
import com.translator.wechat.data.TranslationRepository
import com.translator.wechat.data.api.TranscriptionResult
import com.translator.wechat.data.api.TranslationResult
import com.translator.wechat.data.api.WhisperTranscriber
import com.translator.wechat.util.ClipboardMonitor
import com.translator.wechat.util.LanguageDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class FloatingWindowService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: View? = null
    private var panelView: View? = null
    private var isPanelVisible = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repository = TranslationRepository()
    private lateinit var clipboardMonitor: ClipboardMonitor
    private var whisperTranscriber: WhisperTranscriber? = null
    private var isRecording = false
    private val handler = Handler(Looper.getMainLooper())
    private var dragEndRunnable: Runnable? = null
    private var isDragging = false
    private var lastDragX = 0
    private var lastDragY = 0

    var currentConversationId: Long = 0
    var currentConversationTitle: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        clipboardMonitor = ClipboardMonitor(this)
        startForegroundNotification()
        showBubble()
        startClipboardMonitor()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TRANSLATE_CLIPBOARD -> {
                val text = intent.getStringExtra(EXTRA_TEXT)
                if (!text.isNullOrBlank()) {
                    showPanel()
                    panelView?.findViewById<EditText>(R.id.etInput)?.setText(text)
                    performTranslation(text)
                }
            }
            ACTION_SET_CONVERSATION -> {
                currentConversationId = intent.getLongExtra(EXTRA_CONVERSATION_ID, 0)
                currentConversationTitle = intent.getStringExtra(EXTRA_CONVERSATION_TITLE) ?: ""
                updateConversationLabel()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        clipboardMonitor.stop()
        whisperTranscriber?.release()
        removeBubble()
        removePanel()
        serviceScope.cancel()
    }

    // ──── Foreground Notification ────

    private fun startForegroundNotification() {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(R.drawable.ic_translate)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    // ──── Bubble ────

    private fun showBubble() {
        if (bubbleView != null) return

        val themedContext = ContextThemeWrapper(this, R.style.Theme_WeChatTranslator)
        val inflater = LayoutInflater.from(themedContext)
        bubbleView = inflater.inflate(R.layout.floating_bubble, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 300
        }

        setupBubbleTouchListener(params)
        windowManager.addView(bubbleView, params)
    }

    private fun setupBubbleTouchListener(params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isClick = true

        bubbleView?.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelDragTimeout()
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isClick = true
                    isDragging = false
                    val loc = IntArray(2)
                    view.getLocationOnScreen(loc)
                    lastDragX = loc[0] + view.width / 2
                    lastDragY = loc[1] + view.height / 2
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (dx * dx + dy * dy > 100) {
                        if (isClick) {
                            isClick = false
                            isDragging = true
                        }
                    }
                    params.x = initialX + dx.toInt()
                    params.y = initialY + dy.toInt()
                    try {
                        windowManager.updateViewLayout(bubbleView, params)
                    } catch (_: Exception) {}
                    val loc = IntArray(2)
                    view.getLocationOnScreen(loc)
                    lastDragX = loc[0] + view.width / 2
                    lastDragY = loc[1] + view.height / 2
                    // Schedule timeout-based drag end for WeChat compatibility
                    if (isDragging) {
                        scheduleDragTimeout()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    cancelDragTimeout()
                    if (isClick) {
                        togglePanel()
                    } else {
                        attemptDragToTranslate(lastDragX, lastDragY)
                    }
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelDragTimeout()
                    if (!isClick) {
                        attemptDragToTranslate(lastDragX, lastDragY)
                    }
                    isDragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun scheduleDragTimeout() {
        cancelDragTimeout()
        dragEndRunnable = Runnable {
            if (isDragging) {
                isDragging = false
                Log.d("DragTranslate", "Timeout triggered, using last coords=($lastDragX,$lastDragY)")
                attemptDragToTranslate(lastDragX, lastDragY)
            }
        }
        handler.postDelayed(dragEndRunnable!!, 200)
    }

    private fun cancelDragTimeout() {
        dragEndRunnable?.let { handler.removeCallbacks(it) }
        dragEndRunnable = null
    }

    // ──── Feature 1: Drag-to-translate ────

    private fun attemptDragToTranslate(screenX: Int, screenY: Int) {
        try {
            val service = TranslatorAccessibilityService.instance
            if (service == null) {
                Toast.makeText(this, R.string.accessibility_not_enabled, Toast.LENGTH_SHORT).show()
                return
            }
            val (text, debugInfo) = service.findTextAtPosition(screenX, screenY)
            Log.d("DragTranslate", "Result at ($screenX,$screenY): text=${text?.take(50)}, $debugInfo")
            if (text.isNullOrBlank()) {
                Toast.makeText(this, "未检测到文字\n坐标:($screenX,$screenY) $debugInfo", Toast.LENGTH_LONG).show()
            } else {
                showPanel()
                panelView?.findViewById<EditText>(R.id.etInput)?.setText(text)
                updateDirectionLabel(text)
                performTranslation(text)
            }
        } catch (e: Exception) {
            Log.e("DragTranslate", "Error finding text", e)
            Toast.makeText(this, "取词出错: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ──── Feature 1b: Scan Screen Text ────

    private fun scanScreenText() {
        val service = TranslatorAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, R.string.accessibility_not_enabled, Toast.LENGTH_SHORT).show()
            return
        }

        val texts = service.getAllVisibleText()
        if (texts.isEmpty()) {
            Toast.makeText(this, "未检测到屏幕文字", Toast.LENGTH_SHORT).show()
            return
        }

        if (texts.size == 1) {
            panelView?.findViewById<EditText>(R.id.etInput)?.setText(texts[0])
            updateDirectionLabel(texts[0])
            performTranslation(texts[0])
            return
        }

        val items = texts.toTypedArray()
        val builder = android.app.AlertDialog.Builder(
            ContextThemeWrapper(this, R.style.Theme_WeChatTranslator)
        )
        builder.setTitle("选择要翻译的文字")
        builder.setItems(items) { _, which ->
            val selected = items[which]
            panelView?.findViewById<EditText>(R.id.etInput)?.setText(selected)
            updateDirectionLabel(selected)
            performTranslation(selected)
        }

        val dialog = builder.create()
        dialog.window?.setType(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
        )
        dialog.show()
    }

    // ──── Feature 2: Voice Input (Whisper API) ────

    private fun startVoiceInput() {
        val btnMic = panelView?.findViewById<ImageButton>(R.id.btnMic) ?: return

        if (isRecording) {
            // Stop recording and transcribe
            btnMic.alpha = 0.6f
            isRecording = false
            Toast.makeText(this, "识别中…", Toast.LENGTH_SHORT).show()

            val audioFile = whisperTranscriber?.stopRecording()
            if (audioFile == null || !audioFile.exists()) {
                btnMic.alpha = 1.0f
                Toast.makeText(this, "录音失败", Toast.LENGTH_SHORT).show()
                return
            }

            serviceScope.launch {
                val result = whisperTranscriber?.transcribe(audioFile)
                btnMic.alpha = 1.0f
                when (result) {
                    is TranscriptionResult.Success -> {
                        panelView?.findViewById<EditText>(R.id.etInput)?.setText(result.text)
                        updateDirectionLabel(result.text)
                        performTranslation(result.text)
                    }
                    is TranscriptionResult.Error -> {
                        Toast.makeText(this@FloatingWindowService, result.message, Toast.LENGTH_SHORT).show()
                    }
                    null -> {
                        Toast.makeText(this@FloatingWindowService, R.string.voice_error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            return
        }

        // Start recording
        serviceScope.launch {
            val prefs = com.translator.wechat.util.PreferenceManager(this@FloatingWindowService)
            val endpoint = prefs.getWhisperEndpoint()
            val apiKey = prefs.getWhisperApiKey()
            val model = prefs.getWhisperModel()

            if (apiKey.isBlank()) {
                Toast.makeText(this@FloatingWindowService,
                    "请先在设置中配置语音识别 API Key", Toast.LENGTH_LONG).show()
                return@launch
            }

            whisperTranscriber?.release()
            whisperTranscriber = WhisperTranscriber(endpoint, apiKey, model)

            val started = whisperTranscriber?.startRecording(cacheDir) ?: false
            if (started) {
                isRecording = true
                btnMic.alpha = 0.4f
                Toast.makeText(this@FloatingWindowService, R.string.voice_listening, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this@FloatingWindowService, "录音启动失败，请检查麦克风权限", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ──── Panel ────

    private fun togglePanel() {
        if (isPanelVisible) {
            removePanel()
        } else {
            showPanel()
        }
    }

    private fun showPanel() {
        if (panelView != null) {
            isPanelVisible = true
            return
        }

        val themedContext = ContextThemeWrapper(this, R.style.Theme_WeChatTranslator)
        val inflater = LayoutInflater.from(themedContext)
        panelView = inflater.inflate(R.layout.translation_panel, null)

        val panelWidth = (resources.displayMetrics.widthPixels * 0.9).toInt()
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        setupPanelListeners()
        windowManager.addView(panelView, params)
        isPanelVisible = true
        updateConversationLabel()

        val clipText = clipboardMonitor.getCurrentClipText()
        if (!clipText.isNullOrBlank()) {
            val lang = LanguageDetector.detectLanguage(clipText)
            if (lang != com.translator.wechat.util.Language.UNKNOWN) {
                panelView?.findViewById<EditText>(R.id.etInput)?.setText(clipText)
                updateDirectionLabel(clipText)
                performTranslation(clipText)
            }
        }
    }

    private fun setupPanelListeners() {
        val etInput = panelView?.findViewById<EditText>(R.id.etInput)
        val btnTranslate = panelView?.findViewById<Button>(R.id.btnTranslate)
        val btnCopy = panelView?.findViewById<Button>(R.id.btnCopy)
        val btnFavorite = panelView?.findViewById<Button>(R.id.btnFavorite)
        val btnClose = panelView?.findViewById<ImageButton>(R.id.btnClose)
        val btnSwap = panelView?.findViewById<ImageButton>(R.id.btnSwap)
        val btnMic = panelView?.findViewById<ImageButton>(R.id.btnMic)
        val tvResult = panelView?.findViewById<TextView>(R.id.tvResult)

        btnTranslate?.setOnClickListener {
            val text = etInput?.text?.toString()?.trim()
            if (!text.isNullOrBlank()) {
                performTranslation(text)
            }
        }

        btnCopy?.setOnClickListener {
            val resultText = tvResult?.text?.toString()
            if (!resultText.isNullOrBlank()) {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("translation", resultText))
                Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
            }
        }

        btnFavorite?.setOnClickListener {
            Toast.makeText(this, R.string.favorite, Toast.LENGTH_SHORT).show()
        }

        btnClose?.setOnClickListener {
            removePanel()
        }

        btnSwap?.setOnClickListener {
            val inputText = etInput?.text?.toString() ?: ""
            val resultText = tvResult?.text?.toString() ?: ""
            if (resultText.isNotBlank()) {
                etInput?.setText(resultText)
                tvResult?.text = inputText
                updateDirectionLabel(resultText)
            }
        }

        btnMic?.setOnClickListener {
            startVoiceInput()
        }

        panelView?.findViewById<ImageButton>(R.id.btnScan)?.setOnClickListener {
            scanScreenText()
        }

        etInput?.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                val text = etInput.text?.toString() ?: ""
                updateDirectionLabel(text)
            }
        }
    }

    // ──── Conversation Context ────

    private fun updateConversationLabel() {
        val tv = panelView?.findViewById<TextView>(R.id.tvConversation) ?: return
        if (currentConversationId > 0) {
            tv.visibility = View.VISIBLE
            tv.text = getString(R.string.conversation_context, currentConversationTitle)
        } else {
            tv.visibility = View.GONE
        }
    }

    // ──── Translation ────

    private fun updateDirectionLabel(text: String) {
        val language = LanguageDetector.detectLanguage(text)
        val label = LanguageDetector.getDirectionLabel(language)
        panelView?.findViewById<TextView>(R.id.tvDirection)?.text = label
    }

    private fun performTranslation(text: String) {
        val progressBar = panelView?.findViewById<ProgressBar>(R.id.progressBar)
        val tvResult = panelView?.findViewById<TextView>(R.id.tvResult)
        val btnTranslate = panelView?.findViewById<Button>(R.id.btnTranslate)

        progressBar?.visibility = View.VISIBLE
        btnTranslate?.isEnabled = false
        tvResult?.text = getString(R.string.translating)
        updateDirectionLabel(text)

        serviceScope.launch {
            val result = repository.translate(text, currentConversationId)
            progressBar?.visibility = View.GONE
            btnTranslate?.isEnabled = true

            when (result) {
                is TranslationResult.Success -> {
                    tvResult?.text = result.text
                }
                is TranslationResult.Error -> {
                    tvResult?.text = result.message
                    Toast.makeText(this@FloatingWindowService, result.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ──── Cleanup ────

    private fun removePanel() {
        panelView?.let {
            windowManager.removeView(it)
            panelView = null
        }
        isPanelVisible = false
    }

    private fun removeBubble() {
        bubbleView?.let {
            windowManager.removeView(it)
            bubbleView = null
        }
    }

    private fun startClipboardMonitor() {
        clipboardMonitor.start { text ->
            if (isPanelVisible) {
                panelView?.findViewById<EditText>(R.id.etInput)?.setText(text)
                updateDirectionLabel(text)
                performTranslation(text)
            }
        }
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_TRANSLATE_CLIPBOARD = "com.translator.wechat.TRANSLATE_CLIPBOARD"
        const val ACTION_SET_CONVERSATION = "com.translator.wechat.SET_CONVERSATION"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_CONVERSATION_TITLE = "extra_conversation_title"
        var isRunning = false
            private set
    }
}
