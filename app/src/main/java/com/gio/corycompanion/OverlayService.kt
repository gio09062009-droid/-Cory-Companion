package com.gio.corycompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.abs

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var overlayRoot: LinearLayout? = null
    private var statusText: TextView? = null
    private var micButton: Button? = null
    private var visionButton: Button? = null
    private var mediaProjection: MediaProjection? = null
    private var screenVision: ScreenVisionCapture? = null
    private var visionSending = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaPlayer: MediaPlayer? = null
    private var listening = false
    private var speaking = false
    private var muted = false
    private var restarting = false
    private val restartTask = Runnable {
        restarting = false
        if (!muted && !speaking && isRunning) startListening()
    }
    private val conversation = JSONArray()
    private var lastHeard = ""
    private var currentMode = "deredere"

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startAsForeground()
        showCompanion()
        startListening()
    }

    private fun startAsForeground() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Cory Companion · Micrófono activo")
            .setContentText("Cory escucha mientras la ventana flotante está activada.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Cory flotante y micrófono", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    private fun showCompanion() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(7), dp(7), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.rgb(28, 19, 42))
                cornerRadius = dp(30).toFloat()
                setStroke(dp(1), Color.rgb(174, 119, 218))
            }
        }
        val logo = TextView(this).apply {
            text = "✦"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(231, 194, 255))
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.rgb(76, 43, 101))
                shape = GradientDrawable.OVAL
            }
        }
        root.addView(logo, LinearLayout.LayoutParams(dp(42), dp(42)))
        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, dp(5), 0)
        }
        val name = TextView(this).apply {
            text = "Cory"
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        statusText = TextView(this).apply {
            text = "Escuchando…"
            textSize = 9f
            setTextColor(Color.rgb(192, 235, 207))
            maxLines = 1
        }
        textColumn.addView(name)
        textColumn.addView(statusText)
        root.addView(textColumn, LinearLayout.LayoutParams(0, dp(42), 1f))

        micButton = Button(this).apply {
            text = "Ⅱ"
            textSize = 15f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundButton(Color.rgb(105, 67, 139))
            setOnClickListener {
                muted = !muted
                if (muted) stopListening() else startListening()
                updateMicUi()
            }
        }
        root.addView(micButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(5) })

        visionButton = Button(this).apply {
            text = "◉"
            textSize = 15f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundButton(Color.rgb(65, 91, 125))
            setOnClickListener {
                if (screenVision != null) stopScreenVision()
                else {
                    val request = Intent(this@OverlayService, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_REQUEST_SCREEN_VISION
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                    startActivity(request)
                }
            }
        }
        root.addView(visionButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(5) })

        val close = Button(this).apply {
            text = "×"
            textSize = 20f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundButton(Color.rgb(74, 43, 62))
            setOnClickListener { stopSelf() }
        }
        root.addView(close, LinearLayout.LayoutParams(dp(34), dp(38)))
        val params = WindowManager.LayoutParams(
            dp(252), dp(64), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = dp(12); y = dp(150) }

        logo.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var downX = 0f
            private var downY = 0f
            private var moved = false
            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x; startY = params.y
                        downX = event.rawX; downY = event.rawY; moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()
                        if (abs(dx) > dp(5) || abs(dy) > dp(5)) moved = true
                        params.x = (startX - dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceAtLeast(0)
                        try { windowManager.updateViewLayout(root, params) } catch (_: Exception) {}
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            startActivity(Intent(this@OverlayService, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        }
                        return true
                    }
                }
                return true
            }
        })
        overlayRoot = root
        try { windowManager.addView(root, params) } catch (_: Exception) { stopSelf() }
    }

    private fun roundButton(color: Int) = GradientDrawable().apply {
        setColor(color)
        shape = GradientDrawable.OVAL
    }

    private fun updateMicUi() {
        micButton?.text = if (muted) "▶" else "Ⅱ"
        statusText?.text = when {
            muted -> "Micrófono pausado"
            speaking -> "Cory está hablando…"
            listening -> "Escuchando…"
            else -> "Preparando micrófono…"
        }
        statusText?.setTextColor(if (muted) Color.LTGRAY else Color.rgb(192, 235, 207))
    }

    private fun startListening() {
        if (muted || speaking || listening || !SpeechRecognizer.isRecognitionAvailable(this)) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) statusText?.text = "Voz no disponible"
            return
        }
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
                    recognizer.setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { listening = true; updateMicUi() }
                        override fun onBeginningOfSpeech() { statusText?.text = "Te escucho…" }
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { listening = false }
                        override fun onError(error: Int) {
                            listening = false
                            scheduleRestart()
                        }
                        override fun onResults(results: Bundle?) {
                            listening = false
                            val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                            if (heard.isNotBlank() && heard != lastHeard) {
                                lastHeard = heard
                                statusText?.text = "Te escuché"
                                sendToCory(heard)
                            } else scheduleRestart()
                        }
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PY")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-PY")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            listening = false
            scheduleRestart()
        }
    }

    private fun scheduleRestart() {
        if (muted || speaking || restarting) return
        restarting = true
        handler.removeCallbacks(restartTask)
        handler.postDelayed(restartTask, 900)
    }

    private fun stopListening() {
        listening = false
        handler.removeCallbacks(restartTask)
        restarting = false
        try { speechRecognizer?.cancel() } catch (_: Exception) {}
        updateMicUi()
    }

    private fun sendToCory(text: String) {
        if (speaking) return
        stopListening()
        statusText?.text = "Cory está pensando…"
        thread {
            try {
                val messages = JSONArray()
                val start = (conversation.length() - 12).coerceAtLeast(0)
                for (i in start until conversation.length()) messages.put(conversation.getJSONObject(i))
                messages.put(JSONObject().put("role", "user").put("content", text))
                val payload = JSONObject().put("messages", messages).put("mode", currentMode)
                val connection = (URL("$API_URL/api/chat").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 45000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) throw Exception("API HTTP $code")
                val json = JSONObject(body)
                val reply = json.optString("reply").ifBlank {
                    json.optString("response").ifBlank { json.optString("text") }
                }
                if (reply.isBlank()) throw Exception("Respuesta vacía")
                conversation.put(JSONObject().put("role", "user").put("content", text))
                conversation.put(JSONObject().put("role", "model").put("content", reply))
                while (conversation.length() > 20) conversation.remove(0)
                handler.post { speakReply(reply) }
            } catch (e: Exception) {
                handler.post {
                    statusText?.text = "No pude conectar. Reintentando…"
                    scheduleRestart()
                }
            }
        }
    }

    private fun speakReply(reply: String) {
        statusText?.text = reply.take(34)
        speaking = true
        listening = false
        updateMicUi()
        thread {
            var audioFile: File? = null
            try {
                val connection = (URL("$API_URL/api/tts").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 45000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject().put("text", reply.take(1000)).put("mode", currentMode)
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode !in 200..299) throw Exception("TTS no disponible")
                audioFile = File(cacheDir, "cory-reply-${System.currentTimeMillis()}.mp3")
                connection.inputStream.use { input -> audioFile!!.outputStream().use { input.copyTo(it) } }
                connection.disconnect()
                handler.post {
                    try {
                        mediaPlayer?.release()
                        mediaPlayer = MediaPlayer().apply {
                            setDataSource(audioFile!!.absolutePath)
                            setOnCompletionListener {
                                it.release()
                                mediaPlayer = null
                                audioFile?.delete()
                                speaking = false
                                updateMicUi()
                                scheduleRestart()
                            }
                            setOnErrorListener { player, _, _ ->
                                player.release(); mediaPlayer = null
                                audioFile?.delete()
                                speaking = false
                                updateMicUi()
                                scheduleRestart()
                                true
                            }
                            prepare()
                            start()
                        }
                    } catch (_: Exception) {
                        audioFile?.delete()
                        speaking = false
                        updateMicUi()
                        scheduleRestart()
                    }
                }
            } catch (_: Exception) {
                audioFile?.delete()
                handler.post {
                    speaking = false
                    statusText?.text = "No pude reproducir la voz"
                    updateMicUi()
                    scheduleRestart()
                }
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentMode = intent?.getStringExtra("personality_mode")
            ?.takeIf { it in listOf("deredere", "tsundere", "skull") } ?: currentMode
        if (intent?.action == MainActivity.ACTION_START_SCREEN_VISION) {
            val resultCode = intent.getIntExtra(MainActivity.EXTRA_PROJECTION_RESULT, 0)
            val data = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(MainActivity.EXTRA_PROJECTION_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Intent>(MainActivity.EXTRA_PROJECTION_DATA)
            }
            if (data != null) startScreenVision(resultCode, data)
        }
        return START_NOT_STICKY
    }

    private fun startScreenVision(resultCode: Int, data: Intent) {
        if (screenVision != null) return
        try {
            val notification = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Cory Companion · Visión activa")
                .setContentText("Cory revisa la pantalla con tu permiso. Tocá ◉ para detener.")
                .setOngoing(true)
                .build()
            when {
                Build.VERSION.SDK_INT >= 34 -> startForeground(
                    NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
                Build.VERSION.SDK_INT >= 29 -> startForeground(
                    NOTIFICATION_ID,
                    notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
                else -> startForeground(NOTIFICATION_ID, notification)
            }
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("No se obtuvo permiso de captura")
            mediaProjection = projection
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    handler.post { cleanupScreenVision("Visión detenida por Android") }
                }
            }, handler)
            screenVision = ScreenVisionCapture(
                this,
                projection,
                { image -> sendVisionImage(image) },
                { status -> handler.post { statusText?.text = status } }
            )
            screenVision?.start()
            visionButton?.text = "■"
            statusText?.text = "Visión activa · cada 2 s"
            isVisionActive = true
        } catch (e: Exception) {
            cleanupScreenVision("No se pudo activar la visión")
        }
    }

    private fun sendVisionImage(image: String) {
        if (visionSending) return
        visionSending = true
        statusText?.text = "Analizando cambio de pantalla…"
        thread {
            try {
                val payload = JSONObject()
                    .put("image", image)
                    .put("mode", currentMode)
                    .put("prompt", "Observa este cambio importante en mi pantalla. Resume brevemente qué cambió y qué podría necesitar. No inventes información.")
                val connection = (URL("$API_URL/api/vision").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 35000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (code !in 200..299) throw Exception("Visión HTTP $code")
                val reply = JSONObject(body).optString("reply").trim()
                if (reply.isNotBlank()) {
                    handler.post {
                        if (!speaking && screenVision != null) speakReply(reply)
                    }
                }
            } catch (_: Exception) {
                handler.post {
                    if (screenVision != null) statusText?.text = "Visión activa · esperando cambios"
                }
            } finally {
                visionSending = false
            }
        }
    }

    private fun stopScreenVision() {
        cleanupScreenVision("Visión detenida")
    }

    private fun cleanupScreenVision(message: String) {
        try { screenVision?.stop() } catch (_: Exception) {}
        screenVision = null
        val projection = mediaProjection
        mediaProjection = null
        try { projection?.stop() } catch (_: Exception) {}
        isVisionActive = false
        visionSending = false
        visionButton?.text = "◉"
        statusText?.text = message
        if (!muted && !speaking) scheduleRestart()
    }

    override fun onDestroy() {
        isRunning = false
        muted = true
        cleanupScreenVision("Visión detenida")
        handler.removeCallbacksAndMessages(null)
        try { speechRecognizer?.cancel(); speechRecognizer?.destroy() } catch (_: Exception) {}
        speechRecognizer = null
        try { mediaPlayer?.stop(); mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        try { overlayRoot?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        overlayRoot = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        @Volatile var isVisionActive: Boolean = false
            private set
        private const val API_URL = "https://cory-ai-api.gio09062009.workers.dev"
        private const val CHANNEL_ID = "cory_overlay"
        private const val NOTIFICATION_ID = 2041
    }
}
