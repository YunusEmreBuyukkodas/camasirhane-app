package com.yunus.camasirhane.ui.theme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object ThemeState {
    private var prefs: SharedPreferences? = null
    private val _isDarkTheme = MutableStateFlow(true)
    val isDarkTheme = _isDarkTheme.asStateFlow()

    fun initialize(context: Context) {
        prefs = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)
        val savedTheme = prefs?.getBoolean("is_dark_theme", true) ?: true
        _isDarkTheme.value = savedTheme
    }

    fun setDarkTheme(isDark: Boolean) {
        _isDarkTheme.value = isDark
        prefs?.edit()?.putBoolean("is_dark_theme", isDark)?.apply()
    }
}
