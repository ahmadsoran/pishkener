package com.pishkener.app

import androidx.compose.ui.unit.LayoutDirection
import com.pishkener.app.translation.AppLanguage
import com.pishkener.app.translation.TranslationBundle
import com.pishkener.app.translation.TranslationJsonParser
import com.pishkener.app.translation.TranslationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TranslationTest {

    @Test
    fun availableLangsAssetParsesAllExpectedLanguages() {
        val manifestFile = File("src/main/assets/langs/available_langs.json")
        assertTrue("available_langs.json must exist at ${manifestFile.absolutePath}", manifestFile.exists())

        val langs = TranslationJsonParser.parseAvailableLanguages(manifestFile.readText(Charsets.UTF_8))
        val codes = langs.map { it.code }
        assertEquals(listOf("en", "ckb", "ar", "fr", "es", "de"), codes)

        val en = langs.first { it.code == "en" }
        assertEquals("English", en.title)
        assertEquals("EN.json", en.path)
        assertFalse(en.isRtl)
        assertEquals(LayoutDirection.Ltr, en.layoutDirection)
        assertEquals("langs/EN.json", en.resolvedAssetPath)

        val ckb = langs.first { it.code == "ckb" }
        assertTrue(ckb.isRtl)
        assertEquals(LayoutDirection.Rtl, ckb.layoutDirection)
        assertEquals("langs/CKB.json", ckb.resolvedAssetPath)

        val ar = langs.first { it.code == "ar" }
        assertTrue(ar.isRtl)
        assertEquals(LayoutDirection.Rtl, ar.layoutDirection)
        assertEquals("langs/AR.json", ar.resolvedAssetPath)

        for (ltrCode in listOf("fr", "es", "de")) {
            val lang = langs.first { it.code == ltrCode }
            assertFalse("$ltrCode should be LTR", lang.isRtl)
            assertEquals(LayoutDirection.Ltr, lang.layoutDirection)
        }
    }

    @Test
    fun allRegisteredLanguagesMatchEnglishKeysAndPlaceholders() {
        val manifestFile = File("src/main/assets/langs/available_langs.json")
        val langs = TranslationJsonParser.parseAvailableLanguages(manifestFile.readText(Charsets.UTF_8))
        val enFlat = TranslationJsonParser.flattenJson(File("src/main/assets/langs/EN.json").readText(Charsets.UTF_8))
        val placeholderRegex = Regex("""\{\{[^}]+}}""")

        for (lang in langs) {
            val langFile = File("src/main/assets/${lang.resolvedAssetPath}")
            assertTrue("${lang.path} must exist at ${langFile.absolutePath}", langFile.exists())

            val flat = TranslationJsonParser.flattenJson(langFile.readText(Charsets.UTF_8))
            val missingKeys = enFlat.keys - flat.keys
            val extraKeys = flat.keys - enFlat.keys
            assertTrue("${lang.path} missing keys: $missingKeys", missingKeys.isEmpty())
            assertTrue("${lang.path} extra keys: $extraKeys", extraKeys.isEmpty())

            val blankKeys = flat.filterValues { it.isBlank() }.keys
            assertTrue("${lang.path} has blank values for keys: $blankKeys", blankKeys.isEmpty())

            for ((key, enValue) in enFlat) {
                val enPlaceholders = placeholderRegex.findAll(enValue).map { it.value }.toSet()
                val langPlaceholders = placeholderRegex.findAll(flat.getValue(key)).map { it.value }.toSet()
                assertEquals(
                    "${lang.path} placeholder mismatch at key '$key'",
                    enPlaceholders,
                    langPlaceholders
                )
            }
        }
    }

    @Test
    fun enJsonAssetFlattensCleanlyWithNoBlankValues() {
        val enFile = File("src/main/assets/langs/EN.json")
        assertTrue("EN.json must exist at ${enFile.absolutePath}", enFile.exists())

        val flat = TranslationJsonParser.flattenJson(enFile.readText(Charsets.UTF_8))
        assertTrue("EN.json should contain many keys", flat.size > 150)
        assertEquals("Live", flat["nav.live"])
        assertEquals("Settings", flat["settings.title"])
        assertEquals("Language", flat["settings.language.title"])
        assertEquals("Pishkener", flat["app.name"])

        val blankKeys = flat.filterValues { it.isBlank() }.keys
        assertTrue("EN.json has blank values for keys: $blankKeys", blankKeys.isEmpty())
    }

    @Test
    fun fallbackAndPlaceholderInterpolationWork() {
        val fallback = mapOf(
            "common.save" to "Save",
            "greeting" to "Hello {{name}}, score {{score}}/100"
        )
        val custom = mapOf(
            "greeting" to "سڵاو {{name}}، خاڵ {{score}}/100"
        )
        val ckb = AppLanguage(code = "ckb", title = "کوردی (سۆرانی)", path = "CKB.json", direction = "rtl")
        val bundle = TranslationBundle(language = ckb, strings = custom, fallback = fallback)

        assertEquals("سڵاو Ahmed، خاڵ 92/100", bundle.t("greeting", "name" to "Ahmed", "score" to 92))
        // Missing key in custom language falls back to EN
        assertEquals("Save", bundle.t("common.save"))
        // Missing key everywhere returns the key itself
        assertEquals("does.not.exist", bundle.t("does.not.exist"))
    }

    @Test
    fun rtlDetectionHonorsExplicitDirectionAndCodePrefixes() {
        val explicitRtl = AppLanguage(code = "xx", title = "Test RTL", path = "XX.json", direction = "rtl")
        assertTrue(explicitRtl.isRtl)
        assertEquals(LayoutDirection.Rtl, explicitRtl.layoutDirection)

        val explicitLtrOverride = AppLanguage(code = "ar", title = "Arabic LTR override", path = "AR.json", direction = "ltr")
        assertFalse(explicitLtrOverride.isRtl)
        assertEquals(LayoutDirection.Ltr, explicitLtrOverride.layoutDirection)

        assertTrue(AppLanguage(code = "ar", title = "Arabic", path = "AR.json").isRtl)
        assertTrue(AppLanguage(code = "ckb-IQ", title = "Sorani", path = "CKB.json").isRtl)
        assertTrue(AppLanguage(code = "fa", title = "Persian", path = "FA.json").isRtl)
        assertTrue(AppLanguage(code = "he", title = "Hebrew", path = "HE.json").isRtl)
        assertFalse(AppLanguage(code = "en", title = "English", path = "EN.json").isRtl)
        assertFalse(AppLanguage(code = "fr", title = "Français", path = "FR.json").isRtl)
    }

    @Test
    fun resolvedAssetPathHandlesBothRelativeAndPrefixedPaths() {
        assertEquals("langs/EN.json", AppLanguage("en", "English", "EN.json").resolvedAssetPath)
        assertEquals("langs/AR.json", AppLanguage("ar", "Arabic", "langs/AR.json").resolvedAssetPath)
        assertEquals("langs/CKB.json", AppLanguage("ckb", "Kurdish", "/langs/CKB.json").resolvedAssetPath)
    }

    @Test
    fun aiLanguageRuleEnforcesChosenLanguageRegardlessOfPromptLanguage() {
        val arabic = AppLanguage(code = "ar", title = "العربية", path = "AR.json", direction = "rtl")
        val rule = TranslationManager.buildAiLanguageRule(arabic)
        assertTrue(rule.contains("العربية"))
        assertTrue(rule.contains("ar"))
        assertTrue(rule.contains("even if the user writes their prompt in a different language"))
        assertTrue(rule.contains("Do NOT switch to the language used in the user's prompt"))
    }
}
