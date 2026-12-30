package com.clipcaptions.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * A phrase saved from the caption box: the words as heard, their translation, and the languages.
 * [savedAt] also identifies it. [step] and [due] are its practice progress (see [Practice]).
 */
data class Phrase(
    val original: String,
    val translation: String?,
    val language: String,
    val target: String,
    val savedAt: Long,
    val step: Int = 0,
    val due: Long = 0L,
) {
    val canPractise: Boolean get() = Practice.canPractise(original, translation)

    /** Still waiting for its translation. A failed one was once saved as the words themselves. */
    val needsTranslation: Boolean
        get() = language.isNotEmpty() && language != target && HeardLog.real(original, translation) == null
}

/**
 * The phrases you've saved with ☆, kept in a small file on the phone. Each save also keeps the
 * previous good copy, and a damaged file is set aside rather than written over, so the list can't
 * be lost to one bad save.
 */
object PhraseBook {

    private const val FILE_NAME = "phrases.json"
    private const val BACKUP_NAME = "phrases.backup.json"
    private const val DAMAGED_NAME = "phrases.damaged.json"
    private const val MAX_PHRASES = 2000

    // The list as last read or saved. Every screen and the caption service share this one process.
    private var cache: List<Phrase>? = null

    private fun file(context: Context, name: String = FILE_NAME) = File(context.applicationContext.filesDir, name)

    /** Newest first. */
    @Synchronized
    fun all(context: Context): List<Phrase> {
        cache?.let { return it }
        val main = file(context)
        val backup = file(context, BACKUP_NAME)
        val list = when {
            !main.isFile && !backup.isFile -> emptyList()
            else -> read(main) ?: run {
                if (main.isFile) {
                    try {
                        main.copyTo(file(context, DAMAGED_NAME), overwrite = true)
                    } catch (ignored: Exception) {
                    }
                    Diagnostics.note(context, "The saved phrases file was damaged; used the backup copy")
                }
                read(backup).orEmpty()
            }
        }
        cache = list
        return list
    }

    /** The phrases in [f], newest first, or null if it's missing or damaged. */
    private fun read(f: File): List<Phrase>? {
        if (!f.isFile) return null
        return try {
            val array = JSONArray(f.readText())
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                Phrase(
                    original = o.optString("original"),
                    translation = if (o.has("translation")) o.optString("translation") else null,
                    language = o.optString("language"),
                    target = o.optString("target"),
                    savedAt = o.optLong("savedAt"),
                    step = o.optInt("step"),
                    due = o.optLong("due"),
                )
            }.sortedByDescending { it.savedAt }
        } catch (e: Exception) {
            null
        }
    }

    fun count(context: Context): Int = all(context).size

    /** Phrases ready to practise now, longest overdue first. */
    fun due(context: Context, now: Long = System.currentTimeMillis()): List<Phrase> =
        all(context).filter { it.canPractise && it.due <= now }.sortedBy { it.due }

    /** Saves a phrase and returns it as saved, or null if you already have it. */
    @Synchronized
    fun add(context: Context, phrase: Phrase): Phrase? {
        val existing = all(context)
        val newest = existing.firstOrNull()
        if (find(context, phrase.original, phrase.language) != null) return null
        // savedAt identifies a phrase, so no two may share it.
        val saved = if (newest != null && phrase.savedAt <= newest.savedAt) phrase.copy(savedAt = newest.savedAt + 1) else phrase
        write(context, (listOf(saved) + existing).take(MAX_PHRASES))
        return saved
    }

    /** Saves several at once, leaving out any you already have. Returns how many were added. */
    @Synchronized
    fun addAll(context: Context, phrases: List<Phrase>): Int {
        val existing = all(context)
        val new = phrases.filter { find(context, it.original, it.language) == null }
        if (new.isEmpty()) return 0
        val first = maxOf(System.currentTimeMillis(), (existing.firstOrNull()?.savedAt ?: 0L) + 1)
        // The first of them ends up at the top of the list.
        val numbered = new.mapIndexed { i, p -> p.copy(savedAt = first + new.size - i) }
        write(context, (numbered + existing).take(MAX_PHRASES))
        return new.size
    }

    /** The saved phrase with these words, if there is one. */
    fun find(context: Context, original: String, language: String): Phrase? =
        all(context).firstOrNull { it.language == language && it.original.trim().equals(original.trim(), ignoreCase = true) }

    /** Changes the phrase saved at [savedAt]. Does nothing if it's been deleted since. */
    @Synchronized
    fun update(context: Context, savedAt: Long, change: (Phrase) -> Phrase) {
        val existing = all(context)
        val before = existing.firstOrNull { it.savedAt == savedAt } ?: return
        val after = change(before)
        if (after != before) write(context, existing.map { if (it.savedAt == savedAt) after else it })
    }

    @Synchronized
    fun remove(context: Context, savedAt: Long) {
        write(context, all(context).filter { it.savedAt != savedAt })
    }

    /**
     * Translates the words of the phrase saved at [savedAt] with a translation that's already on the
     * phone, and fills it in. [done] is told whether it worked (main thread).
     */
    fun fillTranslation(context: Context, savedAt: Long, translator: CaptionTranslator, done: (Boolean) -> Unit = {}) {
        val app = context.applicationContext
        val asked = all(app).firstOrNull { it.savedAt == savedAt } ?: return done(false)
        translator.translate(asked.original)
            .addOnSuccessListener { translated ->
                // Only if the words are still the ones translated: the rest of the sentence may have arrived.
                update(app, savedAt) { if (it.original == asked.original) it.copy(translation = translated) else it }
                done(true)
            }
            .addOnFailureListener { done(false) }
    }

    /** All the phrases as plain text, for sharing or copying into a notes or flashcard app. */
    fun asText(phrases: List<Phrase>): String = phrases.joinToString("\n\n") { p ->
        val language = Languages.nameFor(p.language)
        if (p.translation.isNullOrBlank() || p.translation == p.original) {
            "${p.original}  ($language)"
        } else {
            "${p.translation}\n${p.original}  ($language)"
        }
    }

    private fun write(context: Context, phrases: List<Phrase>) {
        val array = JSONArray()
        for (p in phrases) {
            array.put(
                JSONObject()
                    .put("original", p.original)
                    .put("language", p.language)
                    .put("target", p.target)
                    .put("savedAt", p.savedAt)
                    .put("step", p.step)
                    .put("due", p.due)
                    .apply { if (p.translation != null) put("translation", p.translation) },
            )
        }
        cache = phrases
        try {
            val f = file(context)
            // Write to a spare file first, so a phone switching off mid-save can't lose the list.
            val spare = file(context, "$FILE_NAME.new")
            FileOutputStream(spare).use { out ->
                out.write(array.toString().toByteArray())
                out.fd.sync()
            }
            // The copy being replaced becomes the backup, but only if it can still be read.
            if (read(f) != null) f.copyTo(file(context, BACKUP_NAME), overwrite = true)
            if (!spare.renameTo(f)) {
                spare.copyTo(f, overwrite = true)
                spare.delete()
            }
        } catch (e: Exception) {
            // A full phone, say. The list stays in memory, and the last good file is untouched.
            Diagnostics.note(context, "Phrases couldn't be saved: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
