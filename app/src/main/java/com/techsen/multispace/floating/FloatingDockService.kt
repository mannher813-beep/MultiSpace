package com.techsen.multispace.floating

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.techsen.multispace.AppInfo
import com.techsen.multispace.loadLaunchableApps
import com.techsen.multispace.launchApp
import kotlin.math.abs

class FloatingDockService : Service() {
    private lateinit var windowManager: WindowManager
    private var dockView: View? = null
    private lateinit var params: WindowManager.LayoutParams

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        startAsForeground()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showDock()
    }

    private fun startAsForeground() {
        val channelId = "multispace_dock"
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "MultiSpace flottant", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("MultiSpace actif")
            .setContentText("La barre multitâche est disponible.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(7, notification)
        }
    }

    private fun showDock() {
        val apps = loadLaunchableApps(this).take(8)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 8, 10, 8)
            setBackgroundColor(Color.rgb(24, 37, 57))
        }
        val title = TextView(this).apply {
            text = "  M  "
            textSize = 18f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { toggleApps(apps) }
        }
        outer.addView(title)
        val scroll = HorizontalScrollView(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        apps.take(5).forEach { app -> row.addView(appButton(app)) }
        scroll.addView(row)
        outer.addView(scroll)
        val close = TextView(this).apply {
            text = "  ×  "
            textSize = 24f
            setTextColor(Color.WHITE)
            setOnClickListener { stopSelf() }
        }
        outer.addView(close)

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 12
            y = 180
        }
        attachDrag(outer)
        dockView = outer
        windowManager.addView(outer, params)
    }

    private fun appButton(app: AppInfo): TextView = TextView(this).apply {
        text = "  ${app.label.take(8)}  "
        textSize = 12f
        setTextColor(Color.WHITE)
        setPadding(4, 12, 4, 12)
        setOnClickListener { launchApp(this@FloatingDockService, app.packageName) }
    }

    private fun toggleApps(apps: List<AppInfo>) {
        val current = dockView as? LinearLayout ?: return
        val existing = current.getChildAt(1) as? HorizontalScrollView ?: return
        current.removeView(existing)
        val scroll = HorizontalScrollView(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        apps.forEach { app ->
            row.addView(TextView(this).apply {
                text = "  ${app.label}  "
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(12, 10, 12, 10)
                setOnClickListener { launchApp(this@FloatingDockService, app.packageName) }
            })
        }
        scroll.addView(row)
        current.addView(scroll, 1)
    }

    private fun attachDrag(view: View) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        params.x = startX + dx
                        params.y = startY + dy
                        dockView?.let { windowManager.updateViewLayout(it, params) }
                        true
                    } else false
                }
                else -> false
            }
        }
    }

    override fun onDestroy() {
        dockView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        dockView = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
