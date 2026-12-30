package com.clipcaptions.app

import android.content.Context

/** Fills in saved phrases that have no translation, using only translations already on the phone. */
object MissingTranslations {

    private var busy = false

    /** Main thread. [changed] is called once at the end, if any were filled in. */
    fun fill(context: Context, changed: () -> Unit) {
        if (busy) return
        val app = context.applicationContext
        val translators = HashMap<String, CaptionTranslator?>()
        val ready = PhraseBook.all(app).filter { it.needsTranslation }.take(50).mapNotNull { p ->
            translators.getOrPut("${p.language}>${p.target}") { onPhone(app, p.language, p.target) }?.let { p to it }
        }
        if (ready.isEmpty()) return
        busy = true
        var waiting = ready.size
        var any = false
        for ((phrase, translator) in ready) {
            PhraseBook.fillTranslation(app, phrase.savedAt, translator) { worked ->
                any = any || worked
                if (--waiting == 0) {
                    busy = false
                    translators.values.forEach { it?.close() }
                    if (any) changed()
                }
            }
        }
    }

    /** A translator between two languages, or null if using it would mean a download. */
    fun onPhone(context: Context, from: String, to: String): CaptionTranslator? {
        val translator = CaptionTranslator.create(context, from, to) ?: return null
        val packs = TranslationPacks.known(context)
        if (translator.usesMozilla || listOf(from, to).all { it == "en" || it in packs }) return translator
        translator.close()
        return null
    }

    /** Gives back the memory translating used, unless captions are using it. */
    fun release() {
        if (!busy && !CaptionService.isRunning) MozEngines.releaseAll()
    }
}
