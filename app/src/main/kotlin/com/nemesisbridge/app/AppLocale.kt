package com.nemesisbridge.app

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * The app is available in English and Arabic. The device's primary language decides:
 * Arabic -> Arabic, anything else -> English.
 *
 * Android's own resource matching would also consider secondary languages in the device's list
 * (e.g. French first, Arabic second would show Arabic), so the choice is made explicitly here.
 */
object AppLocale {
    val ARABIC: Locale = Locale.forLanguageTag("ar")
    val ENGLISH: Locale = Locale.ENGLISH

    fun forDeviceLanguage(language: String): Locale = if (language.equals("ar", ignoreCase = true)) ARABIC else ENGLISH

    fun deviceLanguage(): String = Resources.getSystem().configuration.locales[0]?.language ?: "en"

    fun wrap(base: Context): Context {
        val locale = forDeviceLanguage(deviceLanguage())
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
