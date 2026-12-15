package com.gio.corycompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import android.content.Context

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var overlayRoot: FrameLayout? = null
    private var companionWebView: WebView? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startAsForeground()
        showCompanion()
    }

    private fun startAsForeground() {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Cory Companion")
            .setContentText(getString(R.string.overlay_notification))
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.overlay_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun showCompanion() {
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    applyCompanionOnlyMode()
                }
            }
            setBackgroundColor(Color.TRANSPARENT)
            loadUrl(MainActivity.CORY_URL)
        }
        companionWebView = web

        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = 34f
                setStroke(1, Color.argb(110, 205, 160, 242))
            }
            clipToOutline = true
        }
        root.addView(web, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val closeButton = Button(this).apply {
            text = "×"
            textSize = 19f
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                setColor(Color.argb(210, 42, 27, 54))
                shape = GradientDrawable.OVAL
            }
            setOnClickListener { stopSelf() }
        }
        val closeParams = FrameLayout.LayoutParams(38, 38, Gravity.TOP or Gravity.END)
        root.addView(closeButton, closeParams)

        val layoutParams = WindowManager.LayoutParams(
            dp(220),
            dp(260),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(16)
            y = dp(150)
        }

        root.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var downX = 0f
            private var downY = 0f
            private var moved = false

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = layoutParams.x
                        startY = layoutParams.y
                        downX = event.rawX
                        downY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()
                        if (kotlin.math.abs(dx) > dp(5) || kotlin.math.abs(dy) > dp(5)) moved = true
                        layoutParams.x = (startX - dx).coerceAtLeast(0)
                        layoutParams.y = (startY + dy).coerceAtLeast(0)
                        windowManager.updateViewLayout(view, layoutParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            val launch = Intent(this@OverlayService, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            startActivity(launch)
                        }
                        return true
                    }
                }
                return false
            }
        })

        overlayRoot = root
        try {
            windowManager.addView(root, layoutParams)
        } catch (error: Exception) {
            stopSelf()
        }
    }

    private fun applyCompanionOnlyMode() {
        val css = """
            html,body{width:100%!important;height:100%!important;margin:0!important;background:transparent!important;overflow:hidden!important}
            body:before,body:after{display:none!important}
            .app{width:100%!important;height:100%!important;max-width:none!important;padding:0!important;margin:0!important;gap:0!important}
            header,.chat,.bottom,.toast,.modal{display:none!important}
            .avatar-panel{display:block!important;position:absolute!important;inset:0!important;width:100%!important;height:100%!important;min-height:0!important;flex:none!important;margin:0!important;border:0!important;border-radius:0!important;background:transparent!important;box-shadow:none!important;backdrop-filter:none!important}
            .avatar-panel canvas{width:100%!important;height:100%!important}
            .avatar-status,.avatar-credit{display:none!important}
        """.trimIndent().replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ")
        val script = """
            (function(){
              document.documentElement.style.background='transparent';
              document.body.style.background='transparent';
              var n=document.getElementById('livlivNotice'); if(n)n.hidden=true;
              var d=document.getElementById('detailsModal'); if(d)d.hidden=true;
              var s=document.getElementById('cory-companion-only-css');
              if(!s){s=document.createElement('style');s.id='cory-companion-only-css';document.head.appendChild(s);}
              s.textContent='$css';
            })();
        """.trimIndent()
        companionWebView?.evaluateJavascript(script, null)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        try {
            overlayRoot?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        companionWebView?.apply {
            stopLoading()
            loadUrl("about:blank")
            destroy()
        }
        companionWebView = null
        overlayRoot = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        private const val CHANNEL_ID = "cory_overlay"
        private const val NOTIFICATION_ID = 2041
    }
}
