package com.pishkener.app.translation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

val LocalTranslator = staticCompositionLocalOf<TranslationBundle> { TranslationBundle.EMPTY }

@Composable
fun tr(key: String, vararg args: Pair<String, Any?>): String {
    return LocalTranslator.current.t(key, *args)
}

@Composable
fun currentLanguage(): AppLanguage {
    return LocalTranslator.current.language
}

/**
 * Forces left-to-right layout for technical content islands (hex dumps, AT commands,
 * OBD terminal logs, API keys, WiFi host/port, gauges, and waveforms) even in RTL languages.
 */
@Composable
fun LtrContent(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Ltr,
        content = content
    )
}
