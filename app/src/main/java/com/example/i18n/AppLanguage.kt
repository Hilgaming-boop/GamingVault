package com.example.i18n

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.text.TextUtils
import android.view.View
import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

enum class AppLanguage(
    val code: String,
    val nativeLabel: String,
) {
    SYSTEM("system", "System"),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    PORTUGUESE("pt", "Português"),
    FRENCH("fr", "Français"),
    INDONESIAN("in", "Bahasa Indonesia"),
    ARABIC("ar", "العربية");

    fun resolveLocale(): Locale = when (this) {
        SYSTEM -> Resources.getSystem().configuration.locales.get(0) ?: Locale.ENGLISH
        INDONESIAN -> Locale.forLanguageTag("id")
        else -> Locale.forLanguageTag(code)
    }

    fun layoutDirection(): LayoutDirection {
        val dir = TextUtils.getLayoutDirectionFromLocale(resolveLocale())
        return if (dir == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    }

    companion object {
        fun fromCode(code: String?): AppLanguage {
            val normalized = code?.trim()?.lowercase(Locale.ROOT) ?: return SYSTEM
            if (normalized == "id") return INDONESIAN
            return entries.firstOrNull { it.code.equals(normalized, ignoreCase = true) } ?: SYSTEM
        }
    }
}

fun createLocalizedContext(base: Context, language: AppLanguage): Context {
    val locale = language.resolveLocale()
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    val configContext = base.createConfigurationContext(config)
    return object : ContextWrapper(base) {
        override fun getResources(): Resources = configContext.resources
        override fun getAssets(): AssetManager = configContext.assets
    }
}
