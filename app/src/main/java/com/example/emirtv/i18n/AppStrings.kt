package com.example.emirtv.i18n

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.example.emirtv.EmirTvApplication
import com.example.emirtv.R
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Locale-aware string resolver for non-Composable code (ViewModels, repositories,
 * diagnostics, QR web server, notifications) with deterministic JVM unit-test support.
 *
 * Inside `@Composable` functions, prefer `stringResource(...)` / `pluralStringResource(...)`.
 */
object AppStrings {
    @Volatile
    var testLocaleOverride: Locale? = null

    fun get(@StringRes resId: Int, vararg args: Any): String {
        val appCtx = EmirTvApplication.appContext
        if (appCtx != null) {
            return get(appCtx, resId, *args)
        }
        return JvmXmlFallback.getString(resId, testLocaleOverride ?: Locale.getDefault(), *args)
    }

    fun get(context: Context, @StringRes resId: Int, vararg args: Any): String {
        val localized = AppLanguageManager.localizedContext(context)
        return if (args.isEmpty()) {
            localized.getString(resId)
        } else {
            localized.getString(resId, *args)
        }
    }

    fun plural(@PluralsRes resId: Int, quantity: Int, vararg args: Any): String {
        val appCtx = EmirTvApplication.appContext
        if (appCtx != null) {
            return plural(appCtx, resId, quantity, *args)
        }
        return JvmXmlFallback.getPlural(resId, quantity, testLocaleOverride ?: Locale.getDefault(), *args)
    }

    fun plural(context: Context, @PluralsRes resId: Int, quantity: Int, vararg args: Any): String {
        val localized = AppLanguageManager.localizedContext(context)
        return if (args.isEmpty()) {
            localized.resources.getQuantityString(resId, quantity)
        } else {
            localized.resources.getQuantityString(resId, quantity, *args)
        }
    }

    fun currentLocale(context: Context? = EmirTvApplication.appContext): Locale {
        if (context == null && testLocaleOverride != null) {
            return testLocaleOverride!!
        }
        return AppLanguageManager.effectiveLocale(context)
    }

    /**
     * Pure-JVM fallback used only during host unit tests where Android Resources
     * (`EmirTvApplication.appContext`) are not mounted. Reads the real `strings.xml`
     * files directly so unit tests validate real translations and formatting.
     */
    private object JvmXmlFallback {
        private val stringIdToName: Map<Int, String> by lazy {
            R.string::class.java.fields.mapNotNull { field ->
                runCatching { field.getInt(null) to field.name }.getOrNull()
            }.toMap()
        }

        private val pluralIdToName: Map<Int, String> by lazy {
            runCatching {
                Class.forName("com.example.emirtv.R\$plurals").fields.mapNotNull { field ->
                    runCatching { field.getInt(null) to field.name }.getOrNull()
                }.toMap()
            }.getOrDefault(emptyMap())
        }

        private data class ParsedCatalog(
            val strings: Map<String, String>,
            val plurals: Map<String, Map<String, String>>,
        )

        private val catalogCache = ConcurrentHashMap<String, ParsedCatalog>()

        private fun locateResDir(): File? {
            val candidates = listOf(
                File("src/main/res"),
                File("app/src/main/res"),
            )
            return candidates.firstOrNull { it.isDirectory }
        }

        private fun loadCatalog(folderName: String): ParsedCatalog =
            catalogCache.computeIfAbsent(folderName) {
                val resDir = locateResDir() ?: return@computeIfAbsent ParsedCatalog(emptyMap(), emptyMap())
                val dir = File(resDir, folderName)
                val xmlFiles = dir.listFiles { f ->
                    f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml")
                }?.sortedBy { it.name }.orEmpty()
                if (xmlFiles.isEmpty()) return@computeIfAbsent ParsedCatalog(emptyMap(), emptyMap())

                val strings = mutableMapOf<String, String>()
                val plurals = mutableMapOf<String, Map<String, String>>()
                val factory = DocumentBuilderFactory.newInstance()
                for (xmlFile in xmlFiles) {
                    runCatching {
                        val doc = factory.newDocumentBuilder().parse(xmlFile)
                        val stringNodes = doc.getElementsByTagName("string")
                        for (i in 0 until stringNodes.length) {
                            val el = stringNodes.item(i) as? Element ?: continue
                            val name = el.getAttribute("name").takeIf { it.isNotBlank() } ?: continue
                            strings[name] = unescapeAndroidString(el.textContent.orEmpty())
                        }
                        val pluralNodes = doc.getElementsByTagName("plurals")
                        for (i in 0 until pluralNodes.length) {
                            val el = pluralNodes.item(i) as? Element ?: continue
                            val name = el.getAttribute("name").takeIf { it.isNotBlank() } ?: continue
                            val items = mutableMapOf<String, String>()
                            val itemNodes = el.getElementsByTagName("item")
                            for (j in 0 until itemNodes.length) {
                                val itemEl = itemNodes.item(j) as? Element ?: continue
                                val qty = itemEl.getAttribute("quantity").takeIf { it.isNotBlank() } ?: continue
                                items[qty] = unescapeAndroidString(itemEl.textContent.orEmpty())
                            }
                            plurals[name] = items
                        }
                    }
                }
                ParsedCatalog(strings, plurals)
            }

        private fun unescapeAndroidString(raw: String): String {
            var value = raw
            if (value.length >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length - 1)
            }
            return value
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\'", "'")
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }

        private fun candidateFolders(locale: Locale): List<String> {
            val lang = locale.language.lowercase(Locale.ROOT)
            val region = locale.country.uppercase(Locale.ROOT)
            val folders = mutableListOf<String>()
            if (lang.isNotBlank() && region.isNotBlank()) {
                folders += "values-$lang-r$region"
            }
            if (lang.isNotBlank() && lang != "en") {
                folders += "values-$lang"
            }
            folders += "values"
            return folders
        }

        fun getString(resId: Int, locale: Locale, vararg args: Any): String {
            val key = stringIdToName[resId] ?: return ""
            val template = candidateFolders(locale)
                .firstNotNullOfOrNull { loadCatalog(it).strings[key] }
                ?: return ""
            return formatTemplate(template, locale, *args)
        }

        fun getPlural(resId: Int, quantity: Int, locale: Locale, vararg args: Any): String {
            val key = pluralIdToName[resId] ?: return ""
            val items = candidateFolders(locale)
                .firstNotNullOfOrNull { loadCatalog(it).plurals[key] }
                ?: return ""
            val category = if (quantity == 1) "one" else "other"
            val template = items[category] ?: items["other"] ?: return ""
            return formatTemplate(template, locale, *args)
        }

        private fun formatTemplate(template: String, locale: Locale, vararg args: Any): String {
            if (args.isEmpty()) return template.replace("%%", "%")
            return runCatching { String.format(locale, template, *args) }.getOrDefault(template)
        }
    }
}
