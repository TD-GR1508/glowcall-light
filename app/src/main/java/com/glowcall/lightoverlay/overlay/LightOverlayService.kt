package com.glowcall.lightoverlay.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.glowcall.lightoverlay.MainActivity
import com.glowcall.lightoverlay.R
import com.glowcall.lightoverlay.data.OverlayRepository
import com.glowcall.lightoverlay.model.LightPresets
import com.glowcall.lightoverlay.model.OverlayConfig
import com.glowcall.lightoverlay.tile.GlowTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service managing:
 * 1) A touch-passthrough ScreenLightView drawn over video call apps.
 * 2) An optional draggable floating mini-controller pill.
 * 3) Optional temporary hardware brightness boost with automatic restore on stop/dim.
 */
class LightOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var repository: OverlayRepository
    private lateinit var brightnessController: BrightnessController

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var lightView: ScreenLightView? = null
    private var lightParams: WindowManager.LayoutParams? = null

    private var pillView: DraggablePillLayout? = null
    private var pillParams: WindowManager.LayoutParams? = null

    private var lightEnabled = true

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        repository = OverlayRepository.getInstance(this)
        brightnessController = BrightnessController(this)

        createNotificationChannel()
        observeConfigChanges()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopOverlayService()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                stopOverlayService()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_LIGHT -> {
                lightEnabled = !lightEnabled
                applyState(repository.config.value)
            }
            ACTION_START -> {
                lightEnabled = true
                ensureOverlayAttached()
                applyState(repository.config.value)
            }
            else -> {
                ensureOverlayAttached()
                applyState(repository.config.value)
            }
        }

        promoteForeground()
        repository.setServiceState(running = true, lightOn = lightEnabled)
        GlowTileService.requestSync(this)
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        brightnessController.restoreOriginal()
        detachAllOverlays()
        repository.setServiceState(running = false, lightOn = false)
        GlowTileService.requestSync(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeConfigChanges() {
        serviceScope.launch {
            repository.config.collectLatest { cfg ->
                if (lightView != null) {
                    applyState(cfg)
                }
            }
        }
    }

    private fun ensureOverlayAttached() {
        if (lightView == null) {
            val view = ScreenLightView(this)
            val params = createLightLayoutParams(repository.config.value)
            try {
                windowManager.addView(view, params)
                lightView = view
                lightParams = params
            } catch (_: RuntimeException) {
                stopOverlayService()
                return
            }
        }
        syncPillVisibility(repository.config.value.showFloatingPill)
    }

    private fun syncPillVisibility(shouldShow: Boolean) {
        if (shouldShow && pillView == null) {
            val themedContext = ContextThemeWrapper(this, R.style.Theme_GlowCall)
            val inflated = LayoutInflater.from(themedContext)
                .inflate(R.layout.overlay_floating_pill, null) as DraggablePillLayout
            val params = createPillLayoutParams()

            inflated.onDragDelta = { dx, dy ->
                pillParams?.let { lp ->
                    lp.x += dx
                    lp.y += dy
                    try {
                        windowManager.updateViewLayout(inflated, lp)
                    } catch (_: IllegalArgumentException) {
                    }
                }
            }

            inflated.findViewById<ImageButton>(R.id.pillToggleButton).setOnClickListener {
                lightEnabled = !lightEnabled
                applyState(repository.config.value)
                promoteForeground()
                repository.setServiceState(running = true, lightOn = lightEnabled)
                GlowTileService.requestSync(this)
            }

            inflated.findViewById<ImageButton>(R.id.pillBoostButton).setOnClickListener {
                val current = repository.config.value.intensity
                val next = when {
                    current < 0.65f -> 0.80f
                    current < 0.95f -> 1.00f
                    else -> 0.45f
                }
                if (!lightEnabled) lightEnabled = true
                repository.updateConfig { it.copy(intensity = next) }
                repository.setServiceState(running = true, lightOn = lightEnabled)
                promoteForeground()
            }

            inflated.findViewById<View>(R.id.pillColorDot).setOnClickListener {
                val currentId = repository.config.value.selectedPresetId
                val presets = LightPresets.all
                val idx = presets.indexOfFirst { it.id == currentId }
                val nextPreset = presets[(idx + 1) % presets.size]
                if (!lightEnabled) lightEnabled = true
                repository.updateConfig {
                    it.copy(
                        kelvin = nextPreset.kelvin,
                        hueDegrees = nextPreset.hueDegrees,
                        tintStrength = nextPreset.tintStrength,
                        selectedPresetId = nextPreset.id
                    )
                }
                repository.setServiceState(running = true, lightOn = lightEnabled)
            }

            inflated.findViewById<ImageButton>(R.id.pillCloseButton).setOnClickListener {
                stopOverlayService()
            }

            try {
                windowManager.addView(inflated, params)
                pillView = inflated
                pillParams = params
            } catch (_: RuntimeException) {
            }
        } else if (!shouldShow && pillView != null) {
            detachPill()
        }
    }

    private fun applyState(config: OverlayConfig) {
        lightView?.updateState(config, lightEnabled)
        syncPillVisibility(config.showFloatingPill)

        // Update light window flags (keep screen awake when active).
        lightView?.let { view ->
            lightParams?.let { params ->
                val wantKeepOn = lightEnabled && config.keepScreenOn
                val hasKeepOn = (params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
                if (wantKeepOn != hasKeepOn) {
                    params.flags = if (wantKeepOn) {
                        params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    } else {
                        params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
                    }
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: IllegalArgumentException) {
                    }
                }
            }
        }

        // Update floating pill visual state.
        pillView?.let { pill ->
            val dot = pill.findViewById<View>(R.id.pillColorDot)
            dot.backgroundTintList = ColorStateList.valueOf(config.resolvedRgb())

            val toggleBtn = pill.findViewById<ImageButton>(R.id.pillToggleButton)
            val tint = ContextCompat.getColor(
                this,
                if (lightEnabled) R.color.accent_amber else R.color.text_secondary
            )
            toggleBtn.imageTintList = ColorStateList.valueOf(tint)
        }

        // Apply or restore hardware screen brightness boost.
        if (lightEnabled && config.boostSystemBrightness) {
            brightnessController.applyBoost(config.intensity)
        } else {
            brightnessController.restoreOriginal()
        }
    }

    private fun createLightLayoutParams(config: OverlayConfig): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        if (lightEnabled && config.keepScreenOn) {
            flags = flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun createPillLayoutParams(): WindowManager.LayoutParams {
        val density = resources.displayMetrics.density
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (16 * density).toInt()
            y = (120 * density).toInt()
        }
    }

    private fun detachPill() {
        pillView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        pillView = null
        pillParams = null
    }

    private fun detachAllOverlays() {
        lightView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        lightView = null
        lightParams = null
        detachPill()
    }

    private fun stopOverlayService() {
        lightEnabled = false
        brightnessController.restoreOriginal()
        detachAllOverlays()
        repository.setServiceState(running = false, lightOn = false)
        GlowTileService.requestSync(this)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteForeground() {
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LightOverlayService::class.java).setAction(ACTION_TOGGLE_LIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, LightOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = getString(
            if (lightEnabled) R.string.notif_title_on else R.string.notif_title_paused
        )
        val toggleLabel = getString(
            if (lightEnabled) R.string.notif_action_toggle_off else R.string.notif_action_toggle_on
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_glow_bulb)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(R.drawable.ic_glow_bulb, toggleLabel, toggleIntent)
            .addAction(R.drawable.ic_close, getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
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

    companion object {
        const val ACTION_START = "com.glowcall.lightoverlay.action.START"
        const val ACTION_STOP = "com.glowcall.lightoverlay.action.STOP"
        const val ACTION_TOGGLE_LIGHT = "com.glowcall.lightoverlay.action.TOGGLE_LIGHT"

        private const val CHANNEL_ID = "glowcall_overlay_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, LightOverlayService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, LightOverlayService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }

        fun toggleLight(context: Context) {
            val intent = Intent(context, LightOverlayService::class.java).setAction(ACTION_TOGGLE_LIGHT)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
