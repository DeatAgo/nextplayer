package dev.anilbeesetti.nextplayer.settings.utils

import java.util.Locale

object LocalesHelper {

    fun getAvailableLocales(): List<Pair<String, String>> = try {
        Locale.getISOLanguages()
            .mapNotNull { iso2 ->
                val locale = Locale.forLanguageTag(iso2)
                val key = runCatching { locale.isO3Language }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val language = locale.getDisplayLanguage(Locale.getDefault())
                    .takeIf { it.isNotBlank() && it != iso2 }
                    ?: return@mapNotNull null
                Pair(
                    first = language.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                    second = key,
                )
            }
            .distinctBy { it.second }
            .sortedBy { it.first }
    } catch (e: Exception) {
        e.printStackTrace()
        emptyList()
    }

    fun getLocaleDisplayLanguage(key: String): String = try {
        if (key.isBlank()) return ""
        Locale.forLanguageTag(key)
            .getDisplayLanguage(Locale.getDefault())
            .takeUnless { it.equals(key, ignoreCase = true) }
            ?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            .orEmpty()
    } catch (e: Exception) {
        e.printStackTrace()
        ""
    }
}
