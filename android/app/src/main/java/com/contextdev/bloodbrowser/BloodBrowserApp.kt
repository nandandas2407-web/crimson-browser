package com.contextdev.bloodbrowser

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.contextdev.bloodbrowser.data.BrowserDb
import com.contextdev.bloodbrowser.data.BrowserPrefs
import com.contextdev.bloodbrowser.data.ThemeMode
import com.contextdev.bloodbrowser.engine.CaBundleExporter

class BloodBrowserApp : Application() {
    lateinit var prefs: BrowserPrefs
        private set
    lateinit var db: BrowserDb
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = BrowserPrefs(this)
        db = BrowserDb(this)
        applyTheme(prefs.themeMode)
        com.contextdev.bloodbrowser.engine.NativeBlood.init(this)
        // Warm Android system CA root bundle for Blood Browser native TLS stack.
        Thread { CaBundleExporter.ensureBundle(this) }.start()
    }

    fun applyTheme(mode: ThemeMode) {
        val night = when (mode) {
            ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
            ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(night)
    }
}
