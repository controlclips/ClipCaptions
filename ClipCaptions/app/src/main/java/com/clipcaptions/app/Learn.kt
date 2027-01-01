package com.clipcaptions.app

import java.time.LocalDateTime
import kotlin.random.Random

/** The ways to practise saved phrases. */
enum class LearnMode {
    CARDS, // Read it, remember the meaning, check.
    QUIZ, // Read it, pick the meaning.
    LISTEN, // Hear it, pick the meaning.
    GAP, // Pick the missing word.
    BUILD, // Put the words in order.
    SAY, // See the meaning, say it aloud, check.
}

/**
 * Makes the questions for each way of practising.
 *
 * Contains no Android code so it can be tested on its own (tools/logic-tests).
 */
object Learn {

    private const val MAX_BUILD_WORDS = 10

    fun words(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { word -> word.any { it.isLetterOrDigit() } }

    /** A word without the punctuation around it: "¿Dónde" becomes "Dónde". */
    fun clean(word: String): String = word.trim { !it.isLetterOrDigit() }

    /** The right answer among up to [count] choices, mixed up. Choices that read the same are left out. */
    fun choices(correct: String, others: List<String>, count: Int = 4, random: Random = Random): List<String> {
        val seen = hashSetOf(same(correct))
        val wrong = others.shuffled(random).filter { it.isNotBlank() && seen.add(same(it)) }.take(count - 1)
        return (wrong + correct).shuffled(random)
    }

    private fun same(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    /** How many different wrong answers [others] offers. */
    fun differentFrom(correct: String, others: List<String>): Int =
        others.map { same(it) }.filter { it.isNotEmpty() && it != same(correct) }.distinct().size

    data class Gap(val shown: String, val answer: String)

    /** Blanks out one word of [text], or null if it's too short. Longer words are more worth learning. */
    fun gap(text: String, random: Random = Random): Gap? {
        val parts = text.trim().split(Regex("\\s+"))
        if (words(text).size < 3) return null
        val candidates = parts.indices.filter { clean(parts[it]).length >= 4 }
            .ifEmpty { parts.indices.filter { clean(parts[it]).isNotEmpty() } }
        val i = candidates.random(random)
        val answer = clean(parts[i])
        val blanked = parts.toMutableList().also { it[i] = parts[i].replaceFirst(answer, "_____") }
        return Gap(blanked.joinToString(" "), answer)
    }

    fun canBuild(text: String): Boolean =
        words(text).let { it.size in 3..MAX_BUILD_WORDS && it.map(::same).distinct().size > 1 }

    /** The words of [text], tidied and mixed up, never already in the right order. */
    fun mixed(text: String, random: Random = Random): List<String> {
        val right = buildWords(text)
        repeat(20) {
            val mixed = right.shuffled(random)
            if (mixed != right) return mixed
        }
        return right.reversed()
    }

    /** Lower case at the start, so the capital doesn't give the first word away. */
    fun buildWords(text: String): List<String> = words(text).mapIndexed { i, w ->
        clean(w).let { if (i == 0) it.replaceFirstChar { c -> c.lowercase() } else it }
    }

    fun isRight(built: List<String>, text: String): Boolean = built == buildWords(text)

    /** Whether a phrase suits [mode], given the [others] saved. */
    fun suits(mode: LearnMode, phrase: Pair<String, String>, otherMeanings: List<String>, otherWords: List<String>): Boolean = when (mode) {
        LearnMode.CARDS, LearnMode.SAY -> true
        LearnMode.QUIZ, LearnMode.LISTEN -> differentFrom(phrase.second, otherMeanings) >= 2
        LearnMode.GAP -> words(phrase.first).size >= 3 && differentFrom("", otherWords) >= 4
        LearnMode.BUILD -> canBuild(phrase.first)
    }

    /** The next time the clock reads [minutes] past midnight, always later than [now]. */
    fun nextReminder(now: LocalDateTime, minutes: Int): LocalDateTime {
        val today = now.toLocalDate().atTime(minutes / 60, minutes % 60)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** What the daily reminder says, or null if there's nothing worth saying. */
    fun reminderText(due: Int, streak: Streak): String? = when {
        streak.today > 0 || due == 0 -> null // Already practised today, or nothing is ready.
        streak.days > 1 -> "${phrases(due)} ready. Keep your ${streak.days}-day streak going."
        else -> "${phrases(due)} ready to practise."
    }

    private fun phrases(n: Int) = if (n == 1) "1 phrase" else "$n phrases"

    data class Streak(val days: Int, val lastDay: Long, val today: Int)

    /** After answering one more on [day] (days counted from any fixed date). */
    fun practised(streak: Streak, day: Long): Streak = when (day) {
        streak.lastDay -> streak.copy(today = streak.today + 1)
        streak.lastDay + 1 -> Streak(streak.days + 1, day, 1)
        else -> Streak(1, day, 1)
    }

    /** The streak to show on [day]: it's lost only once a whole day has been missed. */
    fun current(streak: Streak, day: Long): Streak = when (day) {
        streak.lastDay -> streak
        streak.lastDay + 1 -> streak.copy(today = 0)
        else -> Streak(0, 0, 0)
    }
}
