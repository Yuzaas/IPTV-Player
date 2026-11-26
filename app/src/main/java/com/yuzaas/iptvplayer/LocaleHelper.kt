package com.yuzaas.iptvplayer

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleHelper {
    /** Captured before the app ever overrides the default locale. */
    private val systemLocale: Locale = Locale.getDefault()

    fun wrap(base: Context, lang: String): Context {
        val loc = if (lang.isEmpty()) systemLocale else Locale(lang)
        Locale.setDefault(loc)
        if (lang.isEmpty()) return base
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        return base.createConfigurationContext(cfg)
    }
}
