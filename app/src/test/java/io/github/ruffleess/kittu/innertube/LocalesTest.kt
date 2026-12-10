package io.github.ruffleess.kittu.innertube

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocalesTest {
    private fun lang(tag: String) = Locales.language(Locale.forLanguageTag(tag))
    private fun country(tag: String) = Locales.country(Locale.forLanguageTag(tag))

    @Test
    fun stripsExtensionsAndRegions() {
        assertEquals("pl", lang("pl-PL-u-fw-mon"))
        assertEquals("en", lang("en-US-u-mu-celsius"))
        assertEquals("en", lang("en-150"))
        assertEquals("de", lang("de-AT"))
        assertEquals("en-GB", lang("en-GB"))
    }

    @Test
    fun mapsSpecialLanguages() {
        assertEquals("zh-TW", lang("zh-Hant"))
        assertEquals("zh-CN", lang("zh-CN"))
        assertEquals("es-419", lang("es-MX"))
        assertEquals("pt-PT", lang("pt-PT"))
        assertEquals("iw", lang("he-IL"))
        assertEquals("no", lang("nb-NO"))
        assertEquals("ja", lang("ja-JP"))
        assertEquals("ja", lang("ja-JP-u-ca-japanese"))
        assertEquals("en", lang("xx"))
    }

    @Test
    fun validCountries() {
        assertEquals("PL", country("pl-PL-u-fw-mon"))
        assertEquals("US", country("en-150"))
        assertEquals("JP", country("ja-JP"))
        assertEquals("US", country("pl"))
    }
}
