package com.example.floatingkeyboard

import android.content.Context

/** Simple SharedPreferences wrapper holding every persisted setting. */
object Prefs {
    private const val FILE = "floating_keyboard_prefs"

    const val MODE_PANEL = 0
    const val MODE_FOCUS = 1

    const val SIZE_MIN = 32
    const val SIZE_MAX = 96
    const val SIZE_DEFAULT = 48

    const val ALPHA_MIN = 20
    const val ALPHA_MAX = 100
    const val ALPHA_DEFAULT = 80

    private const val KEY_ENABLED = "enabled"
    private const val KEY_SIZE = "size_dp"
    private const val KEY_ALPHA = "alpha_percent"
    private const val KEY_X = "pos_x"
    private const val KEY_Y = "pos_y"
    private const val KEY_MODE = "tap_mode"

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isEnabled(c: Context): Boolean = sp(c).getBoolean(KEY_ENABLED, false)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean(KEY_ENABLED, v).apply()

    fun getSize(c: Context): Int = sp(c).getInt(KEY_SIZE, SIZE_DEFAULT).coerceIn(SIZE_MIN, SIZE_MAX)
    fun setSize(c: Context, v: Int) = sp(c).edit().putInt(KEY_SIZE, v.coerceIn(SIZE_MIN, SIZE_MAX)).apply()

    fun getAlpha(c: Context): Int = sp(c).getInt(KEY_ALPHA, ALPHA_DEFAULT).coerceIn(ALPHA_MIN, ALPHA_MAX)
    fun setAlpha(c: Context, v: Int) = sp(c).edit().putInt(KEY_ALPHA, v.coerceIn(ALPHA_MIN, ALPHA_MAX)).apply()

    fun getX(c: Context): Int = sp(c).getInt(KEY_X, 0)
    fun getY(c: Context): Int = sp(c).getInt(KEY_Y, 400)
    fun setPosition(c: Context, x: Int, y: Int) = sp(c).edit().putInt(KEY_X, x).putInt(KEY_Y, y).apply()

    fun getMode(c: Context): Int = sp(c).getInt(KEY_MODE, MODE_PANEL)
    fun setMode(c: Context, v: Int) = sp(c).edit().putInt(KEY_MODE, v).apply()
}
