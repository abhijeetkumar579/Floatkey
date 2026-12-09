package com.example.floatingkeyboard

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var switchEnable: Switch
    private lateinit var statusOverlay: TextView
    private lateinit var statusNotif: TextView
    private lateinit var statusA11y: TextView
    private lateinit var labelSize: TextView
    private lateinit var labelAlpha: TextView
    private lateinit var seekSize: SeekBar
    private lateinit var seekAlpha: SeekBar
    private lateinit var radioMode: RadioGroup
    private lateinit var testEdit: EditText

    private val handler = Handler(Looper.getMainLooper())
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Target SDK 35 draws edge to edge, so pad the content by the system bars.
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        switchEnable = findViewById(R.id.switch_enable)
        statusOverlay = findViewById(R.id.status_overlay)
        statusNotif = findViewById(R.id.status_notif)
        statusA11y = findViewById(R.id.status_a11y)
        labelSize = findViewById(R.id.label_size)
        labelAlpha = findViewById(R.id.label_alpha)
        seekSize = findViewById(R.id.seek_size)
        seekAlpha = findViewById(R.id.seek_alpha)
        radioMode = findViewById(R.id.radio_mode)
        testEdit = findViewById(R.id.test_edit)

        findViewById<Button>(R.id.btn_overlay).setOnClickListener { openOverlaySettings() }
        findViewById<Button>(R.id.btn_notif).setOnClickListener { requestNotificationAccess() }
        findViewById<Button>(R.id.btn_a11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btn_app_info).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btn_start).setOnClickListener { enableBall() }
        findViewById<Button>(R.id.btn_stop).setOnClickListener {
            FloatingService.stop(this)
            refreshSoon()
        }
        findViewById<Button>(R.id.btn_test).setOnClickListener { testKeyboard() }

        switchEnable.setOnCheckedChangeListener { _, checked ->
            if (updating) return@setOnCheckedChangeListener
            if (checked) {
                enableBall()
            } else {
                FloatingService.stop(this)
                refreshSoon()
            }
        }

        seekSize.max = Prefs.SIZE_MAX - Prefs.SIZE_MIN
        seekSize.progress = Prefs.getSize(this) - Prefs.SIZE_MIN
        seekSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + Prefs.SIZE_MIN
                labelSize.text = getString(R.string.size_label, value)
                if (fromUser) {
                    Prefs.setSize(this@MainActivity, value)
                    FloatingService.refresh(this@MainActivity)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        seekAlpha.max = Prefs.ALPHA_MAX - Prefs.ALPHA_MIN
        seekAlpha.progress = Prefs.getAlpha(this) - Prefs.ALPHA_MIN
        seekAlpha.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + Prefs.ALPHA_MIN
                labelAlpha.text = getString(R.string.alpha_label, value)
                if (fromUser) {
                    Prefs.setAlpha(this@MainActivity, value)
                    FloatingService.refresh(this@MainActivity)
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        labelSize.text = getString(R.string.size_label, Prefs.getSize(this))
        labelAlpha.text = getString(R.string.alpha_label, Prefs.getAlpha(this))

        val checkedId = if (Prefs.getMode(this) == Prefs.MODE_FOCUS) R.id.radio_focus else R.id.radio_panel
        findViewById<RadioButton>(checkedId).isChecked = true
        radioMode.setOnCheckedChangeListener { _, id ->
            Prefs.setMode(
                this,
                if (id == R.id.radio_focus) Prefs.MODE_FOCUS else Prefs.MODE_PANEL
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // Restore the ball if the user had it enabled but the system stopped the service.
        if (Prefs.isEnabled(this) && Settings.canDrawOverlays(this) && !FloatingService.running) {
            try {
                FloatingService.start(this)
            } catch (e: Exception) {
                Toast.makeText(this, R.string.toast_cannot_start, Toast.LENGTH_LONG).show()
            }
        }
        refreshStatus()
        refreshSoon()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun refreshSoon() {
        handler.postDelayed({ refreshStatus() }, 500)
    }

    private fun enableBall() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show()
            openOverlaySettings()
            refreshStatus()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Prefs.setEnabled(this, true)
        try {
            FloatingService.start(this)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.toast_cannot_start, Toast.LENGTH_LONG).show()
        }
        refreshSoon()
    }

    private fun openOverlaySettings() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        )
    }

    private fun requestNotificationAccess() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
    }

    private fun testKeyboard() {
        testEdit.requestFocus()
        val imm = getSystemService(InputMethodManager::class.java)
        imm.showSoftInput(testEdit, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun isNotificationGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val cn = ComponentName(this, InputAccessibilityService::class.java)
        return enabled.split(':').any {
            it.equals(cn.flattenToString(), ignoreCase = true) ||
                it.equals(cn.flattenToShortString(), ignoreCase = true)
        }
    }

    private fun refreshStatus() {
        statusOverlay.text = getString(
            R.string.status_overlay,
            getString(if (Settings.canDrawOverlays(this)) R.string.granted else R.string.not_granted)
        )
        statusNotif.text = getString(
            R.string.status_notif,
            getString(if (isNotificationGranted()) R.string.granted else R.string.not_granted)
        )
        statusA11y.text = getString(
            R.string.status_a11y,
            getString(if (isAccessibilityEnabled()) R.string.granted else R.string.not_granted)
        )
        updating = true
        switchEnable.isChecked = FloatingService.running
        updating = false
    }
}
