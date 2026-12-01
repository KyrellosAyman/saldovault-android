package com.saldovault.app.speech

internal enum class VoiceLanguage(val id: String) {
    AUTOMATIC("auto"), ARABIC("ar"), ENGLISH("en"), MIXED("mixed");

    companion object {
        const val extra = "voiceLanguage"

        fun fromId(id: String?): VoiceLanguage = entries.firstOrNull { it.id == id } ?: AUTOMATIC
    }
}
