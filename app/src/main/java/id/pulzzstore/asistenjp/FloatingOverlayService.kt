package id.pulzzstore.asistenjp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var statusText: TextView? = null
    private var statusDot: View? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    companion object {
        private const val CHANNEL_ID = "asisten_jp_overlay_ch"
        private const val NOTIF_ID = 2026
        const val ACTION_START = "id.pulzzstore.asistenjp.START_OVERLAY"
        const val ACTION_STOP = "id.pulzzstore.asistenjp.STOP_OVERLAY"

        fun start(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateStatusBadge()
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            JPStore.sessionActive = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlayView == null) {
            showOverlay()
        }
        JPStore.overlayVisible = true
        uiHandler.removeCallbacks(tickRunnable)
        uiHandler.post(tickRunnable)
        return START_STICKY
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(tickRunnable)
        overlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        JPStore.overlayVisible = false
        super.onDestroy()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun pillBg(fillHex: String, strokeHex: String? = null, radiusDp: Int = 20): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    @Suppress("DEPRECATION", "ClickableViewAccessibility")
    private fun showOverlay() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(140)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg("#F2111113", "#3F3F46", 18)
            setPadding(dp(10), dp(6), dp(8), dp(6))
            elevation = dp(8).toFloat()
        }

        // Drag handle & status indicator
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#10B981"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(6)
            }
        }
        statusDot = dot
        container.addView(dot)

        val status = TextView(this).apply {
            text = "SIAP"
            setTextColor(Color.parseColor("#FAFAFA"))
            textSize = 11f
            setPadding(0, 0, dp(8), 0)
        }
        statusText = status
        container.addView(status)

        fun actionButton(label: String, bgHex: String, textHex: String, onClick: () -> Unit): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(Color.parseColor(textHex))
                textSize = 11f
                background = pillBg(bgHex, null, 12)
                setPadding(dp(9), dp(5), dp(9), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener { onClick() }
            }
        }

        container.addView(actionButton("JP", "#10B981", "#052E16") {
            if (!JPStore.sessionActive) {
                JPStore.sessionActive = true
                JPStore.sessionStartMs = System.currentTimeMillis()
            }
            AsistenJPAccessibilityService.instance?.executeForwardJP(false)
            updateStatusBadge()
        })

        container.addView(actionButton("Tanya", "#27272A", "#FAFAFA") {
            AsistenJPAccessibilityService.instance?.triggerAskTemplate()
        })

        container.addView(actionButton("Stop", "#EF4444", "#FFFFFF") {
            AsistenJPAccessibilityService.instance?.triggerStop()
            JPStore.sessionActive = false
            updateStatusBadge()
        })

        val closeBtn = TextView(this).apply {
            text = "×"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 14f
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { stopSelf() }
        }
        container.addView(closeBtn)

        // Smooth drag handling
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    try {
                        wm.updateViewLayout(container, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        overlayView = container
        wm.addView(container, params)
        updateStatusBadge()
    }

    private fun updateStatusBadge() {
        val isBreak = JPStore.checkAndAdvanceSessionBreak(this)
        val dotColor: String
        val label: String
        when {
            !AsistenJPAccessibilityService.isRunning() -> {
                dotColor = "#71717A"
                label = "NO-ACC"
            }
            isBreak -> {
                val sec = JPStore.remainingBreakSec()
                dotColor = "#F59E0B"
                label = String.format("%d:%02d", sec / 60, sec % 60)
            }
            JPStore.sessionActive -> {
                dotColor = "#10B981"
                label = "JALAN"
            }
            else -> {
                dotColor = "#A1A1AA"
                label = "SIAP"
            }
        }
        (statusDot?.background as? GradientDrawable)?.setColor(Color.parseColor(dotColor))
        statusText?.text = label
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            mgr?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val openPending = PendingIntent.getActivity(this, 0, openIntent, flags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jp)
            .setContentTitle("Asisten JP Aktif")
            .setContentText("Overlay lokal siap dipakai di WhatsApp.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .build()
    }
}
