package seyir.app.i18n

import androidx.compose.runtime.staticCompositionLocalOf

/** Supported UI language. */
enum class Language(val code: String) {
    EN("en"),
}

/** Single default UI strings (English). */
object I18n {
    const val SYSTEM = "en"

    @Volatile
    var current: UiStrings = EnglishStrings

    fun resolve(@Suppress("UNUSED_PARAMETER") setting: String = SYSTEM): UiStrings = EnglishStrings
}

/** Composable'ların kullandığı metin takımı. */
val LocalStrings = staticCompositionLocalOf<UiStrings> { EnglishStrings }
