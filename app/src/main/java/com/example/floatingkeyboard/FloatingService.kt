package com.example.floatingkeyboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.max

/**
 * Foreground service that draws the draggable floating ball.
 *
 * Tap behaviour (see README for the honest limitations):
 *  - Panel mode: opens a small focusable overlay window containing a text box. Because that window
 *    owns a real input field, Android lets the default keyboard (Gboard, etc.) appear on top of ANY app.
 *  - Focus mode: if the Accessibility service is enabled, tries to focus a text field in the current app
 *    so the app shows the keyboard itself. Falls back to Panel mode when no field is found.
 */
class FloatingService : Service() {

    companion object {
        const val ACTION_STOP = "com.example.floatingkeyboard.STOP"
        const val ACTION_TOGGLE_INPUT = "com.example.floatingkeyboard.TOGGLE_INPUT"
        const val ACTION_REFRESH = "com.example.floatingkeyboard.REFRESH"

        private const val CHANNEL_ID = "floating_keyboard"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var running: Boolean = false

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, FloatingService::class.java)
            )
        }

        fun stop(context: Context) {
            Prefs.setEnabled(context, false)
            context.stopService(Intent(context, FloatingService::class.java))
        }

        fun refresh(context: Context) {
            if (running) {
                context.startService(
                    Intent(context, FloatingService::class.java).setAction(ACTION_REFRESH)
                )
            }
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var imm: InputMethodManager

    private var ball: ImageView? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var panel: View? = null
    private var panelEdit: EditText? = null

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private val touchSlop: Int by lazy { ViewConfiguration.get(this).scaledTouchSlop }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        imm = getSystemService(InputMethodManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }

        // Must go to the foreground quickly after startForegroundService().
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.toast_cannot_start, Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            Prefs.setEnabled(this, false)
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        if (ball == null) {
            if (!addBall()) {
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            applyAppearance()
        }

        if (intent?.action == ACTION_TOGGLE_INPUT) {
            onBallTap()
        }

        running = true
        Prefs.setEnabled(this, true)
        requestTileUpdate()

        // Do not restart aggressively if the system kills us; the app restores the ball when reopened.
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val view = ball ?: return
        val lp = ballParams ?: return
        clamp(lp)
        try {
            wm.updateViewLayout(view, lp)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        hidePanel()
        ball?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        ball = null
        ballParams = null
        running = false
        requestTileUpdate()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- ball

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addBall(): Boolean {
        val sizePx = dp(Prefs.getSize(this))
        val view = ImageView(this)
        view.setBackgroundResource(R.drawable.ball_bg)
        view.setImageResource(R.drawable.ic_keyboard)
        view.scaleType = ImageView.ScaleType.CENTER_INSIDE
        view.contentDescription = getString(R.string.ball_description)

        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = Prefs.getX(this)
        lp.y = Prefs.getY(this)

        view.setOnTouchListener { _, event -> handleTouch(event) }

        ball = view
        ballParams = lp
        applyAppearanceTo(view, lp)
        clamp(lp)

        return try {
            wm.addView(view, lp)
            true
        } catch (e: Exception) {
            ball = null
            ballParams = null
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun applyAppearance() {
        val view = ball ?: return
        val lp = ballParams ?: return
        applyAppearanceTo(view, lp)
        clamp(lp)
        try {
            wm.updateViewLayout(view, lp)
        } catch (_: Exception) {
        }
    }

    private fun applyAppearanceTo(view: ImageView, lp: WindowManager.LayoutParams) {
        val sizePx = dp(Prefs.getSize(this))
        lp.width = sizePx
        lp.height = sizePx
        val pad = sizePx / 4
        view.setPadding(pad, pad, pad, pad)
        view.alpha = Prefs.getAlpha(this) / 100f
    }

    private fun clamp(lp: WindowManager.LayoutParams) {
        val bounds = wm.currentWindowMetrics.bounds
        lp.x = lp.x.coerceIn(0, max(0, bounds.width() - lp.width))
        lp.y = lp.y.coerceIn(0, max(0, bounds.height() - lp.height))
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        val view = ball ?: return false
        val lp = ballParams ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = lp.x
                startY = lp.y
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    dragging = true
                }
                if (dragging) {
                    lp.x = (startX + dx).toInt()
                    lp.y = (startY + dy).toInt()
                    clamp(lp)
                    try {
                        wm.updateViewLayout(view, lp)
                    } catch (_: Exception) {
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    Prefs.setPosition(this, lp.x, lp.y)
                } else {
                    onBallTap()
                }
                dragging = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return false
    }

    // ------------------------------------------------------------ keyboard

    private fun onBallTap() {
        if (panel != null) {
            hidePanel()
            return
        }
        if (Prefs.getMode(this) == Prefs.MODE_FOCUS) {
            val a11y = InputAccessibilityService.instance
            if (a11y != null && a11y.focusFirstEditable()) {
                return
            }
        }
        showPanel()
    }

    private fun showPanel() {
        if (panel != null) return
        val themed = ContextThemeWrapper(this, R.style.Theme_FloatingKeyboard)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_input, null)
        val edit = v.findViewById<EditText>(R.id.panel_edit)

        v.findViewById<View>(R.id.panel_send).setOnClickListener { sendText() }
        v.findViewById<View>(R.id.panel_close).setOnClickListener { hidePanel() }
        edit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendText()
                true
            } else {
                false
            }
        }
        edit.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                hidePanel()
                true
            } else {
                false
            }
        }

        // No FLAG_NOT_FOCUSABLE here: the window must be focusable to receive keyboard input.
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP
        lp.y = dp(24)
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE

        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show()
            return
        }
        panel = v
        panelEdit = edit

        edit.postDelayed({
            edit.requestFocus()
            imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
            edit.windowInsetsController?.show(WindowInsets.Type.ime())
        }, 150)
    }

    private fun hidePanel() {
        val v = panel ?: return
        val edit = panelEdit
        if (edit != null) {
            imm.hideSoftInputFromWindow(edit.windowToken, 0)
        }
        try {
            wm.removeView(v)
        } catch (_: Exception) {
        }
        panel = null
        panelEdit = null
    }

    private fun sendText() {
        val edit = panelEdit ?: return
        val text = edit.text.toString()
        if (text.isEmpty()) return

        val injected = InputAccessibilityService.instance?.injectText(text) == true
        if (injected) {
            edit.setText("")
            Toast.makeText(this, R.string.toast_sent, Toast.LENGTH_SHORT).show()
        } else {
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("Floating Keyboard", text))
            Toast.makeText(this, R.string.toast_copied, Toast.LENGTH_LONG).show()
        }
    }

    // -------------------------------------------------------- notification

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.setShowBadge(false)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingService::class.java).setAction(ACTION_TOGGLE_INPUT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.notif_action_keyboard), toggleIntent)
            .addAction(0, getString(R.string.notif_action_hide), stopIntent)
            .build()
    }

    private fun requestTileUpdate() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, ToggleTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }
}
