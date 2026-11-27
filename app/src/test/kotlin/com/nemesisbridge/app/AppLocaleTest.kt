package com.nemesisbridge.app

import android.content.res.Resources
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppLocaleTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun `only Arabic maps to Arabic, everything else to English`() {
        assertEquals(AppLocale.ARABIC, AppLocale.forDeviceLanguage("ar"))
        assertEquals(AppLocale.ARABIC, AppLocale.forDeviceLanguage("AR"))
        for (lang in listOf("en", "fr", "de", "tr", "ur", "fa", "zh", "")) {
            assertEquals(lang, AppLocale.ENGLISH, AppLocale.forDeviceLanguage(lang))
        }
    }

    private fun wrappedWithDeviceLocales(vararg tags: String): android.content.Context {
        val sys = Resources.getSystem().configuration
        val saved = sys.locales
        sys.setLocales(LocaleList(*tags.map { Locale.forLanguageTag(it) }.toTypedArray()))
        try {
            return AppLocale.wrap(app)
        } finally {
            sys.setLocales(saved)
        }
    }

    @Test
    fun `Arabic device gets Arabic text and RTL`() {
        val ctx = wrappedWithDeviceLocales("ar-SA")
        assertEquals("الرئيسية", ctx.getString(R.string.nav_home))
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, ctx.resources.configuration.layoutDirection)
    }

    @Test
    fun `English device gets English`() {
        assertEquals("Home", wrappedWithDeviceLocales("en-US").getString(R.string.nav_home))
    }

    @Test
    fun `other languages get English even when Arabic is a secondary device language`() {
        val ctx = wrappedWithDeviceLocales("fr-FR", "ar-EG")
        assertEquals("Home", ctx.getString(R.string.nav_home))
        assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, ctx.resources.configuration.layoutDirection)
    }
}
