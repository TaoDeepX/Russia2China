package com.translator.wechat.util

object LanguageDetector {

    fun detectLanguage(text: String): Language {
        if (text.isBlank()) return Language.UNKNOWN

        var russianCount = 0
        var chineseCount = 0
        var totalLetters = 0

        for (char in text) {
            when {
                char in '\u0400'..'\u04FF' -> {
                    russianCount++
                    totalLetters++
                }
                char in '\u4E00'..'\u9FFF' || char in '\u3400'..'\u4DBF' -> {
                    chineseCount++
                    totalLetters++
                }
                char.isLetter() -> totalLetters++
            }
        }

        if (totalLetters == 0) return Language.UNKNOWN

        return when {
            russianCount > chineseCount -> Language.RUSSIAN
            chineseCount > russianCount -> Language.CHINESE
            russianCount > 0 -> Language.RUSSIAN
            else -> Language.UNKNOWN
        }
    }

    fun getDirectionLabel(language: Language): String {
        return when (language) {
            Language.RUSSIAN -> "俄文 → 中文"
            Language.CHINESE -> "中文 → 俄文"
            Language.UNKNOWN -> "自动检测"
        }
    }
}

enum class Language {
    RUSSIAN, CHINESE, UNKNOWN
}
