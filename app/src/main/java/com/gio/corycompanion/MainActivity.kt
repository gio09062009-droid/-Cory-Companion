package com.gio.corycompanion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var overlayButton: Button
    private var waitingForMicPermission = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 11, 25)
        window.navigationBarColor = Color.rgb(16, 11, 25)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(16, 11, 25)) }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            setBackgroundColor(Color.rgb(16, 11, 25))
            loadUrl(CORY_URL)
        }
        root.addView(webView, FrameLayout.LayoutParams(-1, -1))

        overlayButton = Button(this).apply {
            text = "✦ Cory flotante"
            textSize = 12f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.rgb(112, 65, 151))
                cornerRadius = 48f
                setStroke(1, Color.rgb(205, 160, 242))
            }
            setPadding(18, 8, 18, 8)
            setOnClickListener { toggleOverlay() }
        }
        root.addView(overlayButton, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END
        ).apply { topMargin = 14; marginEnd = 14 })
        setContentView(root)
        if (intent?.action == ACTION_REQUEST_SCREEN_VISION) requestScreenVisionPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == ACTION_REQUEST_SCREEN_VISION) requestScreenVisionPermission()
    }

    private fun requestScreenVisionPermission() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_SCREEN_VISION)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SCREEN_VISION) {
            if (resultCode == RESULT_OK && data != null) {
                val serviceIntent = Intent(this, OverlayService::class.java).apply {
                    action = ACTION_START_SCREEN_VISION
                    putExtra(EXTRA_PROJECTION_RESULT, resultCode)
                    putExtra(EXTRA_PROJECTION_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent) else startService(serviceIntent)
                Toast.makeText(this, "Visión de Cory activada. Podés detenerla desde la ventana flotante.", Toast.LENGTH_LONG).show()
            } else Toast.makeText(this, "No se activó la captura de pantalla.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleOverlay() {
        if (OverlayService.isRunning) {
            stopService(Intent(this, OverlayService::class.java))
            updateOverlayButton(false)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Permití que Cory se muestre sobre otras aplicaciones.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            waitingForMicPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        webView.evaluateJavascript("(localStorage.getItem('cory_ai_personality_v1') || 'deredere')") { rawMode ->
            val mode = rawMode?.trim('"')?.takeIf { it in listOf("deredere", "tsundere", "skull") } ?: "deredere"
            startOverlayService(mode)
        }
    }

    private fun startOverlayService(mode: String) {
        val intent = Intent(this, OverlayService::class.java).putExtra("personality_mode", mode)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        updateOverlayButton(true)
        Toast.makeText(this, "Cory flotante activándose con escucha por voz…", Toast.LENGTH_SHORT).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            waitingForMicPermission = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                if (Settings.canDrawOverlays(this)) {
                    webView.evaluateJavascript("(localStorage.getItem('cory_ai_personality_v1') || 'deredere')") { rawMode ->
                        val mode = rawMode?.trim('"')?.takeIf { it in listOf("deredere", "tsundere", "skull") } ?: "deredere"
                        startOverlayService(mode)
                    }
                }
                else Toast.makeText(this, "Ahora permití que Cory aparezca sobre otras aplicaciones y volvé a activarla.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Cory necesita permiso de micrófono para escucharte.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::overlayButton.isInitialized) updateOverlayButton(OverlayService.isRunning)
    }

    private fun updateOverlayButton(active: Boolean) {
        overlayButton.text = if (active) "✕ Cerrar Cory flotante" else "✦ Cory flotante"
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_REQUEST_SCREEN_VISION = "com.gio.corycompanion.REQUEST_SCREEN_VISION"
        const val ACTION_START_SCREEN_VISION = "com.gio.corycompanion.START_SCREEN_VISION"
        const val EXTRA_PROJECTION_RESULT = "projection_result"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        private const val REQUEST_SCREEN_VISION = 4103
        const val CORY_URL = "https://gio09062009-droid.github.io/Cory-ia-preview/"
        private const val REQUEST_MIC = 4102
    }
}
