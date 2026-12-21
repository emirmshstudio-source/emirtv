package com.example.emirtv.i18n

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.example.emirtv.R
import com.example.emirtv.ui.screens.settings.SettingsSection
import java.util.Locale

/**
 * Single registry of user-selectable app languages.
 *
 * Adding a new language later requires only:
 * 1) Adding its `res/values-<tag>/strings.xml` file,
 * 2) Adding its `<tag>` to `localeFilters` in `app/build.gradle.kts`,
 * 3) Adding one enum entry here.
 */
enum class AppLanguageOption(
    val languageTag: String,
    val nativeLabel: String,
    @get:StringRes val labelResId: Int? = null,
) {
    SYSTEM(
        languageTag = "",
        nativeLabel = "",
        labelResId = R.string.settings_language_system,
    ),
    ENGLISH(
        languageTag = "en",
        nativeLabel = "English",
    ),
    TURKISH(
        languageTag = "tr",
        nativeLabel = "Türkçe",
    );

    companion object {
        val supportedLanguageTags: Set<String> = entries
            .mapNotNull { it.languageTag.takeIf { tag -> tag.isNotBlank() } }
            .toSet()

        fun fromLanguageTag(tag: String?): AppLanguageOption {
            val normalized = tag?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (normalized.isBlank()) return SYSTEM
            val primary = normalized.substringBefore('-').substringBefore('_')
            return entries.firstOrNull {
                it.languageTag.isNotBlank() && it.languageTag.equals(primary, ignoreCase = true)
            } ?: SYSTEM
        }
    }
}

object AppLanguageManager {
    @Volatile
    private var pendingSettingsReopenSection: SettingsSection? = null

    fun markPendingSettingsReopen(section: SettingsSection) {
        pendingSettingsReopenSection = section
    }

    fun consumePendingSettingsReopen(): SettingsSection? {
        val section = pendingSettingsReopenSection
        pendingSettingsReopenSection = null
        return section
    }

    fun currentSelection(): AppLanguageOption {
        val locales = runCatching { AppCompatDelegate.getApplicationLocales() }.getOrNull()
        if (locales == null || locales.isEmpty) return AppLanguageOption.SYSTEM
        return AppLanguageOption.fromLanguageTag(locales[0]?.toLanguageTag())
    }

    fun applySelection(option: AppLanguageOption): Boolean {
        if (currentSelection() == option) return false
        val target = if (option == AppLanguageOption.SYSTEM) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(option.languageTag)
        }
        AppCompatDelegate.setApplicationLocales(target)
        return true
    }

    fun effectiveLocale(context: Context?): Locale {
        val appLocales = runCatching { AppCompatDelegate.getApplicationLocales() }.getOrNull()
        val chosen = if (appLocales != null && !appLocales.isEmpty) appLocales[0] else null
        if (chosen != null) return chosen

        val sysLocale = context?.resources?.configuration?.locales?.let { list ->
            if (!list.isEmpty) list[0] else null
        } ?: Locale.getDefault()

        val primary = sysLocale.language.lowercase(Locale.ROOT)
        return if (primary in AppLanguageOption.supportedLanguageTags) {
            sysLocale
        } else {
            Locale.ENGLISH
        }
    }

    fun effectiveOption(context: Context?): AppLanguageOption {
        val locale = effectiveLocale(context)
        return AppLanguageOption.fromLanguageTag(locale.language).let {
            if (it == AppLanguageOption.SYSTEM) AppLanguageOption.ENGLISH else it
        }
    }

    /**
     * Wraps non-Activity contexts (e.g., Application, Service, WorkManager) so that
     * Android 9-12 (API 28-32) resolves the user's selected per-app locale rather than
     * falling back to the device system locale.
     */
    fun localizedContext(base: Context): Context {
        val appLocales = runCatching { AppCompatDelegate.getApplicationLocales() }.getOrNull()
        if (appLocales == null || appLocales.isEmpty) return base
        val targetLocale = appLocales[0] ?: return base
        val currentLocale = base.resources.configuration.locales.let { list ->
            if (!list.isEmpty) list[0] else null
        }
        if (currentLocale?.toLanguageTag().equals(targetLocale.toLanguageTag(), ignoreCase = true)) {
            return base
        }
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(targetLocale))
        return base.createConfigurationContext(config)
    }
}
