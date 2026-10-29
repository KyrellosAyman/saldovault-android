package com.saldovault.app

private val voiceErrors=listOf(
    "Capture was interrupted. Saved audio can be resumed." to "انقطع التسجيل. يمكنك استكمال الصوت المحفوظ.",
    "Processing paused. Saved audio can be resumed." to "توقف التفريغ مؤقتاً. يمكنك استكمال الصوت المحفوظ.",
    "Speech could not start. Open the app to resume saved audio." to "تعذر بدء الصوت. افتح التطبيق وحاول مجدداً.",
    "Android paused background processing. Saved audio can be resumed from the app." to "أوقف Android التفريغ في الخلفية مؤقتاً. يمكنك استكماله من التطبيق.",
    "Android paused processing. Saved audio can be resumed from the app." to "أوقف Android التفريغ مؤقتاً. يمكنك استكماله من التطبيق.",
    "Speech processing stopped. Saved audio is retained; try Resume saved audio." to "توقفت معالجة الصوت. الصوت المحفوظ متاح؛ حاول استكماله.",
    "Microphone permission was revoked" to "أُلغي الوصول للميكروفون. راجع الإذن قبل التسجيل مجدداً.",
    "Microphone capture interrupted" to "توقف التسجيل. راجع الوصول للميكروفون قبل المحاولة مجدداً.",
    "Audio capture failed" to "تعذر تسجيل الصوت. حاول مجدداً.",
    "Final audio could not be saved" to "تعذر حفظ الجزء الأخير من الصوت. تحقق من المساحة المتاحة.",
    "Playback failed" to "تعذر تشغيل الصوت المحفوظ.",
    "Saved audio could not resume" to "تعذر استكمال الصوت المحفوظ. افتح التطبيق وحاول مجدداً.")

/** Interpret app-owned legacy errors at display time; never rewrite the saved transcript or evidence. */
internal fun voiceFailureMessage(raw:String,arabic:Boolean):String {
    if(raw.isBlank())return ""
    if(raw.contains("ENOSPC",true)||raw.contains("No space left",true))return trDeviceMessage(arabic,"Storage is full. Free space before resuming audio.","المساحة ممتلئة. حرر مساحة قبل استكمال الصوت.")
    val known=voiceErrors.firstOrNull { raw==it.first||raw==it.second }
    return if(known!=null)trDeviceMessage(arabic,known.first,known.second)else trDeviceMessage(arabic,"The audio action couldn't finish. Try again.","تعذر إكمال إجراء الصوت. حاول مجدداً.")
}

/** Display known non-speech markers without changing the original recognition evidence. */
internal fun voiceTranscriptPreview(raw:String,active:Boolean,arabic:Boolean):String {
    val noSpeech=raw.replace("[BLANK_AUDIO]","").isBlank()
    if(raw.isBlank()||active&&noSpeech)return if(active)trDeviceMessage(arabic,"Waiting for transcript…","في انتظار النص…")else trDeviceMessage(arabic,"No transcript is available.","لا يوجد نص متاح.")
    if(noSpeech)return trDeviceMessage(arabic,"No speech recognized. Edit the transcript or record again.","لم يتم التعرف على كلام. عدّل النص أو سجّل من جديد.")
    return raw
}
