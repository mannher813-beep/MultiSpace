package com.techsen.multispace.floating

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.techsen.multispace.AppInfo
import com.techsen.multispace.DockSettings
import com.techsen.multispace.MainActivity
import com.techsen.multispace.MultiSpacePrefs
import com.techsen.multispace.R
import com.techsen.multispace.launchApp
import com.techsen.multispace.loadLaunchableApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class FloatingDockService : Service() {

    companion object {
        const val ACTION_STOP = "com.techsen.multispace.action.STOP"
        const val ACTION_TOGGLE = "com.techsen.multispace.action.TOGGLE"
        const val ACTION_REFRESH = "com.techsen.multispace.action.REFRESH"

        private const val CHANNEL_ID = "multispace_dock"
        private const val NOTIFICATION_ID = 7

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var rootView: View? = null
    private var snapAnimator: ValueAnimator? = null

    private var allApps: List<AppInfo> = emptyList()
    private var currentSettings: DockSettings = DockSettings()
    private var isExpanded: Boolean = false
    private var touchSlop: Int = 12

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            _isRunning.value = false
            stopSelf()
            return
        }

        MultiSpacePrefs.init(this)
        currentSettings = MultiSpacePrefs.current(this)
        isExpanded = !currentSettings.startCollapsed
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        startAsForeground()
        _isRunning.value = true

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (currentSettings.dockOnRight) screenWidth() - dp(64) else dp(8)
            y = (screenHeight() * currentSettings.dockYFraction).roundToInt()
        }

        renderDock()
        reloadApps()

        serviceScope.launch {
            MultiSpacePrefs.settings.collect { updated ->
                val needsRebuild = updated.pinnedPackages != currentSettings.pinnedPackages ||
                    updated.recentPackages != currentSettings.recentPackages ||
                    updated.dockOpacity != currentSettings.dockOpacity
                currentSettings = updated
                if (needsRebuild && rootView != null) {
                    renderDock()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            _isRunning.value = false
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                isExpanded = !isExpanded
                renderDock()
            }
            ACTION_REFRESH -> {
                reloadApps()
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (rootView != null) {
            renderDock()
        }
    }

    private fun reloadApps() {
        serviceScope.launch {
            allApps = loadLaunchableApps(applicationContext, iconSizePx = dp(40))
            if (rootView != null) {
                renderDock()
            }
        }
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingDockService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            11,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setSmallIcon(R.drawable.ic_multispace_mono)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(R.drawable.ic_close, getString(R.string.action_stop), stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun renderDock() {
        removeRootView()

        val newView = if (isExpanded) buildExpandedPanel() else buildBubble()
        newView.alpha = currentSettings.dockOpacity
        rootView = newView

        val estimatedWidth = if (isExpanded) dp(228) else dp(54)
        params.x = if (currentSettings.dockOnRight) {
            (screenWidth() - estimatedWidth - dp(8)).coerceAtLeast(dp(8))
        } else {
            dp(8)
        }
        val maxY = (screenHeight() - dp(120)).coerceAtLeast(dp(48))
        params.y = (screenHeight() * currentSettings.dockYFraction).roundToInt().coerceIn(dp(40), maxY)

        try {
            windowManager.addView(newView, params)
            newView.post { clampAndUpdatePosition(newView) }
        } catch (_: Exception) {
            stopSelf()
        }
    }

    private fun buildBubble(): View {
        val size = dp(52)
        val container = FrameLayout(this).apply {
            contentDescription = getString(R.string.cd_multispace_bubble)
            layoutParams = FrameLayout.LayoutParams(size, size)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(22, 36, 58))
                setStroke(dp(2), Color.rgb(57, 120, 246))
            }
            elevation = dp(8).toFloat()
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_multispace_mono)
            setColorFilter(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(
            icon,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )

        attachDragAndTap(container) {
            isExpanded = true
            renderDock()
        }
        return container
    }

    private fun buildExpandedPanel(): View {
        val panelWidth = dp(224)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumWidth = panelWidth
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.rgb(18, 28, 44))
                setStroke(dp(1), Color.rgb(48, 72, 108))
            }
            elevation = dp(10).toFloat()
        }

        // Header (draggable handle)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(2), dp(8))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_multispace_mono)
            setColorFilter(Color.rgb(142, 177, 255))
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(18), dp(18)))

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), 0, dp(4), 0)
        }
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(
            headerActionButton(R.drawable.ic_dock_home, R.string.action_open_multispace) {
                val open = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                try {
                    startActivity(open)
                } catch (_: Exception) {
                }
                isExpanded = false
                renderDock()
            }
        )

        header.addView(
            headerActionButton(R.drawable.ic_chevron_down, R.string.action_collapse_dock) {
                isExpanded = false
                renderDock()
            }
        )

        header.addView(
            headerActionButton(R.drawable.ic_close, R.string.action_close_dock) {
                stopSelf()
            }
        )

        attachDragAndTap(header, onTap = null)
        panel.addView(header, LinearLayout.LayoutParams(panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Scrollable app list
        val maxScrollHeight = (screenHeight() * 0.48f).roundToInt().coerceAtLeast(dp(160))
        val scroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedSpec = MeasureSpec.makeMeasureSpec(maxScrollHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedSpec)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
        }

        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val appsByPackage = allApps.associateBy { it.packageName }
        val pinnedApps = currentSettings.pinnedPackages.mapNotNull { appsByPackage[it] }
        val primaryApps = if (pinnedApps.isNotEmpty()) pinnedApps else allApps.take(8)
        val primaryTitle = if (pinnedApps.isNotEmpty()) {
            getString(R.string.dock_favorites_title)
        } else {
            getString(R.string.dock_default_title)
        }

        if (allApps.isEmpty()) {
            listContainer.addView(
                TextView(this).apply {
                    text = getString(R.string.apps_loading)
                    setTextColor(Color.rgb(158, 172, 193))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                }
            )
        } else {
            listContainer.addView(sectionLabel(primaryTitle))
            primaryApps.forEach { app -> listContainer.addView(buildAppRow(app)) }

            val primarySet = primaryApps.map { it.packageName }.toSet()
            val recentApps = currentSettings.recentPackages
                .filterNot { it in primarySet }
                .mapNotNull { appsByPackage[it] }
                .take(4)

            if (recentApps.isNotEmpty()) {
                listContainer.addView(sectionLabel(getString(R.string.dock_recent_title)))
                recentApps.forEach { app -> listContainer.addView(buildAppRow(app)) }
            }
        }

        scroll.addView(listContainer, LinearLayout.LayoutParams(panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT))
        panel.addView(scroll, LinearLayout.LayoutParams(panelWidth, LinearLayout.LayoutParams.WRAP_CONTENT))

        return panel
    }

    private fun headerActionButton(iconRes: Int, contentDescRes: Int, onClick: () -> Unit): ImageView {
        val size = dp(28)
        return ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.rgb(214, 224, 240))
            contentDescription = getString(contentDescRes)
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(34, 48, 70))
            }
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = dp(4)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun sectionLabel(textValue: String): TextView = TextView(this).apply {
        text = textValue.uppercase()
        setTextColor(Color.rgb(142, 160, 188))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(6), dp(6), dp(6), dp(4))
    }

    private fun buildAppRow(app: AppInfo): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.rgb(27, 39, 56))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
            setOnClickListener {
                launchApp(
                    context = this@FloatingDockService,
                    packageName = app.packageName,
                    displayLabel = app.label,
                    adjacent = currentSettings.adjacentLaunch
                )
                isExpanded = false
                renderDock()
            }
        }

        val iconView = ImageView(this).apply {
            setImageBitmap(app.icon)
            contentDescription = getString(R.string.cd_app_icon, app.label)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        row.addView(iconView, LinearLayout.LayoutParams(dp(28), dp(28)))

        val labelView = TextView(this).apply {
            text = app.label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), 0, 0, 0)
        }
        row.addView(labelView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        return row
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTap(handle: View, onTap: (() -> Unit)?) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        handle.setOnTouchListener { _, event ->
            val currentRoot = rootView ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).roundToInt()
                    val dy = (event.rawY - touchY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val width = currentRoot.width.takeIf { it > 0 } ?: dp(52)
                        val height = currentRoot.height.takeIf { it > 0 } ?: dp(52)
                        val maxX = (screenWidth() - width - dp(4)).coerceAtLeast(dp(4))
                        val maxY = (screenHeight() - height - dp(16)).coerceAtLeast(dp(36))
                        params.x = (startX + dx).coerceIn(dp(4), maxX)
                        params.y = (startY + dy).coerceIn(dp(36), maxY)
                        safeUpdateViewLayout(currentRoot)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        snapToNearestEdge(currentRoot)
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        onTap?.invoke()
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(view: View) {
        val width = view.width.takeIf { it > 0 } ?: dp(52)
        val screenW = screenWidth()
        val screenH = screenHeight().coerceAtLeast(1)
        val onRight = params.x + width / 2 >= screenW / 2
        val targetX = if (onRight) {
            (screenW - width - dp(8)).coerceAtLeast(dp(8))
        } else {
            dp(8)
        }

        val yFraction = params.y.toFloat() / screenH.toFloat()
        MultiSpacePrefs.saveDockPosition(this, yFraction, onRight)

        val fromX = params.x
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(fromX, targetX).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val activeView = rootView ?: return@addUpdateListener
                params.x = anim.animatedValue as Int
                safeUpdateViewLayout(activeView)
            }
            start()
        }
    }

    private fun clampAndUpdatePosition(view: View) {
        val width = view.width.takeIf { it > 0 } ?: return
        val height = view.height.takeIf { it > 0 } ?: return
        val maxX = (screenWidth() - width - dp(8)).coerceAtLeast(dp(8))
        val maxY = (screenHeight() - height - dp(16)).coerceAtLeast(dp(36))
        params.x = if (currentSettings.dockOnRight) maxX else dp(8)
        params.y = params.y.coerceIn(dp(36), maxY)
        safeUpdateViewLayout(view)
    }

    private fun safeUpdateViewLayout(view: View) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun removeRootView() {
        snapAnimator?.cancel()
        rootView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        rootView = null
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun screenWidth(): Int = resources.displayMetrics.widthPixels

    private fun screenHeight(): Int = resources.displayMetrics.heightPixels

    override fun onDestroy() {
        serviceScope.cancel()
        removeRootView()
        _isRunning.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
