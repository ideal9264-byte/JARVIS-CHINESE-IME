package com.jarvis.ime

/** Conservative formatting only; never substitute names or homophones blindly. */
object SpeechTextCleanup {
    private val metadata = Regex("<\\|(?:zh|yue|en|ja|ko|NEUTRAL|HAPPY|SAD|ANGRY|FEARFUL|DISGUSTED|SURPRISED|Speech|BGM|Music|Applause|Laughter|Cry|Cough|Sneeze|Breath|withitn|woitn|nospeech|Event_UNK|EMO_UNKNOWN|LANG_UNKNOWN)\\|>")
    fun clean(raw: String): String = raw.replace(metadata, "")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("(?<=[\\u3400-\\u9fff]) +(?=[\\u3400-\\u9fff])"), "")
        .replace(Regex(" +([，。！？；：、])"), "$1")
        .trim()
}
