package com.clipcaptions.app

/** A line the captions showed. [key] identifies it. */
data class Heard(
    val key: Long,
    val original: String,
    val translation: String?,
    val language: String,
    val target: String,
    val at: Long,
)

/**
 * The last lines the captions showed, so a phrase can still be saved after you've swiped past it.
 * Held in memory only, never written to the phone's storage: it's gone once Android closes the app.
 *
 * Contains no Android code so it can be tested on its own (tools/logic-tests).
 */
object HeardLog {

    const val MAX = 100

    private val lines = ArrayList<Heard>() // Oldest first.

    // The caption box numbers its lines from 1 each time; this keeps the numbers apart.
    private var session = 0L

    private fun key(line: Int) = session * 1_000_000L + line

    @Synchronized
    fun newSession() {
        session++
    }

    @Synchronized
    fun add(line: Int, original: String, language: String, target: String, at: Long) {
        lines += Heard(key(line), original, null, language, target, at)
        while (lines.size > MAX) lines.removeAt(0)
    }

    @Synchronized
    fun translate(line: Int, translation: String) {
        val i = lines.indexOfFirst { it.key == key(line) }
        if (i >= 0) lines[i] = lines[i].copy(translation = real(lines[i].original, translation))
    }

    /** Pieces of one sentence become one line, where the first of them was, known as [keep] from now on. */
    @Synchronized
    fun merge(ids: List<Int>, keep: Int, original: String, translation: String) {
        val keys = ids.map { key(it) }
        val at = lines.indexOfFirst { it.key in keys }
        if (at < 0) return
        val merged = lines[at].copy(key = key(keep), original = original, translation = real(original, translation))
        lines.removeAll { it.key in keys }
        lines.add(at, merged)
    }

    /** Takes back lines that turned out to be heard in the wrong language. */
    @Synchronized
    fun forget(ids: List<Int>) {
        val keys = ids.map { key(it) }
        lines.removeAll { it.key in keys }
    }

    @Synchronized
    fun find(line: Int): Heard? = lines.firstOrNull { it.key == key(line) }

    @Synchronized
    fun newest(): Heard? = lines.lastOrNull()

    /** Newest first. */
    @Synchronized
    fun all(): List<Heard> = lines.reversed()

    @Synchronized
    fun clear() = lines.clear()

    /** When a translation fails the box shows the words as heard: that isn't a translation. */
    fun real(original: String, translation: String?): String? =
        translation?.takeUnless { it.isBlank() || it.trim().equals(original.trim(), ignoreCase = true) }
}
