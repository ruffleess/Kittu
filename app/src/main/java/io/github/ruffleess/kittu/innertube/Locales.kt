package io.github.ruffleess.kittu.innertube

import java.util.Locale

object Locales {
    private val supported = setOf(
        "af", "am", "ar", "as", "az", "be", "bg", "bn", "bs", "ca", "cs", "da", "de", "el", "en", "en-GB", "en-IN",
        "es", "es-419", "es-US", "et", "eu", "fa", "fi", "fil", "fr", "fr-CA", "gl", "gu", "hi", "hr", "hu", "hy",
        "id", "is", "it", "iw", "ja", "ka", "kk", "km", "kn", "ko", "ky", "lo", "lt", "lv", "mk", "ml", "mn", "mr",
        "ms", "my", "ne", "nl", "no", "or", "pa", "pl", "pt", "pt-PT", "ro", "ru", "si", "sk", "sl", "sq", "sr",
        "sr-Latn", "sv", "sw", "ta", "te", "th", "tr", "uk", "ur", "uz", "vi", "zh-CN", "zh-HK", "zh-TW", "zu",
    )

    private val aliases = mapOf("he" to "iw", "in" to "id", "nb" to "no", "nn" to "no", "tl" to "fil", "ji" to "yi")

    private val latinAmerica = setOf(
        "AR", "BO", "CL", "CO", "CR", "CU", "DO", "EC", "GT", "HN", "MX", "NI", "PA", "PE", "PR", "PY", "SV", "UY", "VE",
    )

    private val countries = Locale.getISOCountries().toSet()

    fun language(locale: Locale): String {
        val base = locale.language.lowercase().let { aliases[it] ?: it }
        val region = locale.country.uppercase()
        val candidate = when (base) {
            "zh" -> when {
                region == "HK" || region == "MO" -> "zh-HK"
                region == "TW" || locale.script == "Hant" -> "zh-TW"
                else -> "zh-CN"
            }
            "es" -> when {
                region == "US" -> "es-US"
                region in latinAmerica || region == "419" -> "es-419"
                else -> "es"
            }
            "pt" -> if (region == "BR" || region.isEmpty()) "pt" else "pt-PT"
            "sr" -> if (locale.script == "Latn") "sr-Latn" else "sr"
            "fr" -> if (region == "CA") "fr-CA" else "fr"
            "en" -> if (region == "GB" || region == "IN") "en-$region" else "en"
            else -> base
        }
        return candidate.takeIf { it in supported } ?: "en"
    }

    fun country(locale: Locale): String = locale.country.uppercase().takeIf { it in countries } ?: "US"
}
