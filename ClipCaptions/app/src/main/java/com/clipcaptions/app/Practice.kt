package com.clipcaptions.app

/**
 * Decides which saved phrases to practise and when each comes back, like a box of flashcards:
 * every time you know a phrase it waits longer before it returns; one you miss starts again.
 *
 * Contains no Android code so it can be tested on its own (tools/logic-tests).
 */
object Practice {

    /** Phrases in one go: short enough to finish while waiting for a bus. */
    const val SESSION_SIZE = 15

    /** The highest step: a phrase here is as good as learned, and returns once a month. */
    const val TOP_STEP = 5

    private const val HOUR = 60 * 60 * 1000L
    private const val DAY = 24 * HOUR

    // Days until a phrase returns, by step.
    private val waitDays = longArrayOf(0, 1, 3, 7, 14, 30)

    /** A phrase's step and when it's next due (ms), after an answer. */
    data class Progress(val step: Int, val due: Long)

    /**
     * After an answer at [now]. A phrase missed earlier in the same session ([missedBefore]) only goes to
     * the first step when it's then known, so it's back tomorrow.
     */
    fun answer(step: Int, knew: Boolean, missedBefore: Boolean, now: Long): Progress {
        if (!knew) return Progress(0, now)
        val next = if (missedBefore) 1 else (step.coerceIn(0, TOP_STEP) + 1).coerceAtMost(TOP_STEP)
        // Four hours early, so practising at 8 tonight and 7 tomorrow still counts as the next day.
        return Progress(next, now + waitDays[next] * DAY - 4 * HOUR)
    }

    /** Only a phrase with a real translation can be a flashcard. */
    fun canPractise(original: String, translation: String?): Boolean =
        !translation.isNullOrBlank() && original.isNotBlank() &&
            !translation.trim().equals(original.trim(), ignoreCase = true)

    /** One sitting: the phrases still to show, in order. [T] is whatever identifies a phrase. */
    class Session<T>(cards: List<T>) {
        private val queue = ArrayDeque(cards)
        private val missed = HashSet<T>()

        /** How many different phrases are in this sitting, and how many are finished. */
        val total = cards.size
        var finished = 0
            private set

        /** Phrases known first time. */
        var firstTime = 0
            private set

        val current: T? get() = queue.firstOrNull()

        fun missedBefore(card: T) = card in missed

        /** Moves on. A missed phrase comes back after the next two, or sooner if fewer are left. */
        fun answer(knew: Boolean) {
            val card = queue.removeFirstOrNull() ?: return
            if (knew) {
                finished++
                if (card !in missed) firstTime++
            } else {
                missed += card
                queue.add(minOf(2, queue.size), card)
            }
        }
    }
}
