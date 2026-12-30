package com.clipcaptions.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.Toast
import java.util.Locale

/**
 * Reads saved phrases aloud with the voices already on the phone. Only offline voices are used, so
 * phrases never leave the phone. Asking for the same phrase again says it slowly. Call [close] when the
 * screen closes.
 */
class PhraseSpeaker(private val context: Context) {

    private var ready = false
    private var failed = false
    private var waiting: Request? = null
    private var last: String? = null

    private class Request(val text: String, val language: String, val onProblem: () -> Unit)

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status -> started(status) }

    private fun started(status: Int) {
        // Android can answer before the constructor above has finished, so carry on a moment later.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (status != TextToSpeech.SUCCESS) {
                failed = true
                waiting?.let {
                    say("This phone has no text-to-speech voices.")
                    it.onProblem()
                }
                waiting = null
                return@post
            }
            ready = true
            // "Assistant" sound isn't captured by our own captions if they're running.
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            val request = waiting
            waiting = null
            request?.let { speak(it.text, it.language, it.onProblem) }
        }
    }

    /** Reads [text] aloud in [language] (a code such as "es"), or says why it can't and calls [onProblem]. */
    fun speak(text: String, language: String, onProblem: () -> Unit = {}) {
        if (failed) {
            say("This phone has no text-to-speech voices.")
            onProblem()
            return
        }
        if (!ready) {
            waiting = Request(text, language, onProblem)
            return
        }
        val voice = offlineVoice(language)
        if (voice == null) {
            say("There's no offline ${Languages.nameFor(language)} voice on this phone. Add one, then try again.")
            try {
                context.startActivity(
                    Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(tts.defaultEngine),
                )
            } catch (ignored: Exception) {
                // No page for adding voices on this phone: the message above still explains it.
            }
            onProblem()
            return
        }
        tts.voice = voice
        val slowly = last == text
        last = if (slowly) null else text
        tts.setSpeechRate(if (slowly) 0.55f else 0.9f)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "phrase")
    }

    private fun offlineVoice(language: String): Voice? {
        val wanted = iso3(Locale.forLanguageTag(language)) ?: return null
        val voices = try {
            tts.voices
        } catch (e: Exception) {
            null
        }.orEmpty()
        val country = Locale.getDefault().country
        return voices
            .filter { voice ->
                !voice.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty() &&
                    iso3(voice.locale) == wanted
            }
            .maxByOrNull { it.quality + if (it.locale.country == country) 50 else 0 }
    }

    /** "es", "es-ES" and Samsung's "spa" all become "spa". */
    private fun iso3(locale: Locale): String? = try {
        locale.isO3Language.takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    private fun say(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun stop() {
        waiting = null
        if (ready) tts.stop()
    }

    fun close() {
        waiting = null
        tts.shutdown()
    }
}
