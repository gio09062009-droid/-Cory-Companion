package com.gio.corycompanion

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var overlayButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(16, 11, 25)
        window.navigationBarColor = Color.rgb(16, 11, 25)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(16, 11, 25))
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            setBackgroundColor(Color.rgb(16, 11, 25))
            loadUrl(CORY_URL)
        }
        root.addView(webView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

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
        val buttonParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END
        ).apply {
            topMargin = 14
            marginEnd = 14
        }
        root.addView(overlayButton, buttonParams)
        setContentView(root)
    }

    private fun toggleOverlay() {
        if (OverlayService.isRunning) {
            stopService(Intent(this, OverlayService::class.java))
            updateOverlayButton(false)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Permití que Cory se muestre sobre otras aplicaciones.", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        val intent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        updateOverlayButton(true)
        Toast.makeText(this, "Cory flotante activándose…", Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        if (::overlayButton.isInitialized) updateOverlayButton(OverlayService.isRunning)
    }

    private fun updateOverlayButton(active: Boolean) {
        overlayButton.text = if (active) "✕ Cerrar Cory flotante" else "✦ Cory flotante"
    }

    override fun onDestroy() {
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val CORY_URL = "https://gio09062009-droid.github.io/Cory-ia-preview/"
    }
}
