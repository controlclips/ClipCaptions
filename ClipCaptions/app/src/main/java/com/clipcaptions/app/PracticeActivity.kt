package com.clipcaptions.app

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * One sitting of practice, in one of the ways in [LearnMode]. Whichever way, you see a phrase, answer,
 * see whether you were right, and [Practice] decides when it comes back.
 */
class PracticeActivity : AppCompatActivity() {

    private lateinit var counter: TextView
    private lateinit var progress: ProgressBar
    private lateinit var language: TextView
    private lateinit var question: TextView
    private lateinit var listen: View
    private lateinit var divider: View
    private lateinit var answer: TextView
    private lateinit var show: MaterialButton
    private lateinit var answers: View
    private lateinit var choices: LinearLayout
    private lateinit var tray: ChipGroup
    private var mode = LearnMode.CARDS
    private var onlyLanguage: String? = null
    private val built = ArrayList<Chip>()
    private lateinit var speaker: PhraseSpeaker

    // Phrases are identified by when they were saved.
    private var session = Practice.Session<Long>(emptyList())

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_practice)
        padForSystemBars(findViewById(R.id.root), dp(20f), dp(16f))
        counter = findViewById(R.id.counter)
        progress = findViewById(R.id.progress)
        language = findViewById(R.id.language)
        question = findViewById(R.id.question)
        listen = findViewById(R.id.listen)
        divider = findViewById(R.id.divider)
        answer = findViewById(R.id.answer)
        show = findViewById(R.id.show)
        answers = findViewById(R.id.answers)
        choices = findViewById(R.id.choices)
        tray = findViewById(R.id.tray)
        mode = LearnMode.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_MODE) } ?: LearnMode.CARDS
        onlyLanguage = intent.getStringExtra(EXTRA_LANGUAGE)
        speaker = PhraseSpeaker(this)

        findViewById<View>(R.id.close).setOnClickListener { finish() }
        findViewById<View>(R.id.knew).setOnClickListener { answered(true) }
        findViewById<View>(R.id.didNot).setOnClickListener { answered(false) }
        listen.setOnClickListener { currentPhrase()?.let { speaker.speak(it.original, it.language) } }
        startSession()
    }

    override fun onStop() {
        speaker.stop()
        super.onStop()
    }

    override fun onDestroy() {
        speaker.close()
        super.onDestroy()
    }

    private fun startSession() {
        // The ones due, longest waiting first, then others for extra practice. Answers are saved as you go.
        val now = System.currentTimeMillis()
        val (due, later) = suitable(this, mode, onlyLanguage).partition { it.due <= now }
        session = Practice.Session((due.sortedBy { it.due } + later.shuffled()).take(Practice.SESSION_SIZE).map { it.savedAt })
        showCard()
    }

    private fun currentPhrase(): Phrase? {
        val key = session.current ?: return null
        return PhraseBook.all(this).firstOrNull { it.savedAt == key }
    }

    private fun showCard() {
        progress.max = session.total.coerceAtLeast(1)
        progress.progress = if (session.total == 0) 1 else session.finished
        val phrase = currentPhrase()
        if (phrase == null) {
            showEnd()
            return
        }
        counter.text = "${session.finished + 1} of ${session.total}"
        language.visibility = View.VISIBLE
        language.text = Languages.nameFor(phrase.language)
        divider.visibility = View.INVISIBLE
        answers.visibility = View.GONE
        show.visibility = View.GONE
        choices.removeAllViews()
        tray.removeAllViews()
        built.clear()
        // Listening gives the phrase away when the question is the phrase itself.
        listen.visibility = if (mode in listOf(LearnMode.CARDS, LearnMode.QUIZ, LearnMode.LISTEN)) View.VISIBLE else View.GONE
        val meaning = phrase.translation.orEmpty()
        when (mode) {
            LearnMode.CARDS -> ask(phrase.original, getString(R.string.practise_prompt)) { showButton(phrase) }
            LearnMode.SAY -> ask(meaning, "Say it aloud in ${Languages.nameFor(phrase.language)}.") { showButton(phrase) }
            LearnMode.QUIZ -> ask(phrase.original, getString(R.string.practise_prompt)) {
                choose(phrase, meaning, otherMeanings(phrase))
            }
            LearnMode.LISTEN -> {
                ask("Listen…", "What did you hear? Tap the speaker to hear it again slowly.") { choose(phrase, meaning, otherMeanings(phrase)) }
                speaker.speak(phrase.original, phrase.language) {
                    // No voice for this language: read it instead.
                    if (session.current == phrase.savedAt) question.text = phrase.original
                }
            }
            LearnMode.GAP -> {
                val gap = Learn.gap(phrase.original)
                if (gap == null) {
                    ask(phrase.original, getString(R.string.practise_prompt)) { showButton(phrase) }
                } else {
                    ask(gap.shown, meaning) { choose(phrase, gap.answer, otherWords(phrase)) }
                }
            }
            LearnMode.BUILD -> ask(meaning, "Tap the words in order.") { build(phrase) }
        }
    }

    private fun ask(text: String, prompt: String, then: () -> Unit) {
        question.text = text
        answer.text = prompt
        answer.setTextColor(getColor(R.color.cc_muted))
        then()
    }

    private fun otherMeanings(phrase: Phrase): List<String> {
        val others = PhraseBook.all(this).filter { it.canPractise && it.target == phrase.target && it.savedAt != phrase.savedAt }
        val sameLanguage = others.filter { it.language == phrase.language }
        return (if (sameLanguage.size >= 3) sameLanguage else others).mapNotNull { it.translation }
    }

    private fun otherWords(phrase: Phrase): List<String> {
        val inPhrase = Learn.words(phrase.original).map { Learn.clean(it).lowercase() }.toSet()
        return PhraseBook.all(this).filter { it.language == phrase.language }
            .flatMap { Learn.words(it.original) }.map { Learn.clean(it) }
            .filter { it.length >= 3 && it.lowercase() !in inPhrase }
    }

    private fun showButton(phrase: Phrase) {
        show.visibility = View.VISIBLE
        show.setText(R.string.show_answer)
        show.setOnClickListener {
            reveal(phrase)
            show.visibility = View.GONE
            answers.visibility = View.VISIBLE
        }
    }

    /** The whole phrase and its meaning, whichever way round it was asked. */
    private fun reveal(phrase: Phrase) {
        divider.visibility = View.VISIBLE
        listen.visibility = View.VISIBLE
        question.text = phrase.original
        answer.text = phrase.translation
        answer.setTextColor(getColor(R.color.cc_ink))
    }

    /** Up to four buttons, one of them right. */
    private fun choose(phrase: Phrase, right: String, others: List<String>) {
        val buttons = Learn.choices(right, others).map { text ->
            (layoutInflater.inflate(R.layout.item_choice, choices, false) as MaterialButton).also {
                it.text = text
                choices.addView(it)
            }
        }
        for (button in buttons) {
            button.setOnClickListener {
                val correct = button.text.toString() == right
                for (b in buttons) {
                    b.isClickable = false
                    if (b.text.toString() == right) paint(b, R.color.cc_right) else if (b == button) paint(b, R.color.cc_wrong) else b.alpha = 0.45f
                }
                reveal(phrase)
                next(correct)
            }
        }
    }

    private fun paint(button: MaterialButton, colour: Int) {
        button.backgroundTintList = ColorStateList.valueOf(getColor(colour))
        button.setTextColor(getColor(R.color.cc_on_answer))
    }

    /** The words as chips: tapping one adds it to the end, tapping it again takes it back. */
    private fun build(phrase: Phrase) {
        fun line() = built.joinToString(" ") { it.text }
        for (word in Learn.mixed(phrase.original)) {
            val chip = Chip(this).apply {
                text = word
                textSize = 17f
            }
            chip.setOnClickListener {
                if (chip in built) built.remove(chip) else built.add(chip)
                chip.alpha = if (chip in built) 0.35f else 1f
                answer.text = line().ifEmpty { "Tap the words in order." }
                if (built.size < tray.childCount) return@setOnClickListener
                val correct = Learn.isRight(built.map { it.text.toString() }, phrase.original)
                val yours = line()
                tray.removeAllViews()
                reveal(phrase)
                if (!correct) answer.text = "${phrase.translation}\n\nYou put: $yours"
                next(correct)
            }
            tray.addView(chip)
        }
    }

    /** Says whether that was right, and waits for you to go on. */
    private fun next(correct: Boolean) {
        language.text = if (correct) "Right!" else "Not quite"
        show.visibility = View.VISIBLE
        show.setText(R.string.next)
        show.setOnClickListener { answered(correct) }
    }

    private fun answered(knew: Boolean) {
        val key = session.current ?: return
        val missedBefore = session.missedBefore(key)
        PhraseBook.update(this, key) {
            val now = System.currentTimeMillis()
            // Extra practice of one that isn't due yet can't hurry it along, only bring it back if missed.
            if (knew && it.due > now) return@update it
            val next = Practice.answer(it.step, knew, missedBefore, now)
            it.copy(step = next.step, due = next.due)
        }
        StreakStore.record(this)
        speaker.stop()
        session.answer(knew)
        showCard()
    }

    /** The end of a sitting, or nothing to practise. */
    private fun showEnd() {
        counter.text = ""
        language.visibility = View.GONE
        listen.visibility = View.GONE
        divider.visibility = View.VISIBLE
        answers.visibility = View.GONE
        choices.removeAllViews()
        tray.removeAllViews()
        show.visibility = View.VISIBLE
        answer.setTextColor(getColor(R.color.cc_muted))
        val left = suitable(this, mode, onlyLanguage).count { it.due <= System.currentTimeMillis() }
        when {
            session.total > 0 -> {
                question.text = "Well done!"
                val streak = StreakStore.now(this).days
                answer.text = "You got ${session.firstTime} of ${session.total} first time. " +
                    "The ones you missed come back tomorrow." +
                    if (streak > 1) "\n\n$streak days in a row!" else ""
            }
            else -> {
                question.text = getString(R.string.phrases_empty_title)
                answer.text = "While captions are on, tap ☆ on the caption box to save a phrase, then practise it here."
            }
        }
        if (left > 0) {
            show.setText(R.string.practise_more)
            show.setOnClickListener { startSession() }
        } else {
            show.setText(R.string.finish)
            show.setOnClickListener { finish() }
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val EXTRA_LANGUAGE = "language"

        /** The saved phrases that can be practised in [mode], in [language] or (if null) all of them. */
        fun suitable(context: Context, mode: LearnMode, language: String?): List<Phrase> {
            val all = PhraseBook.all(context).filter { it.canPractise }
            val meanings = all.groupBy({ it.target }, { it.translation.orEmpty() })
            val words = all.groupBy({ it.language }, { it.original }).mapValues { (_, texts) ->
                texts.flatMap { Learn.words(it) }.map { Learn.clean(it) }.filter { it.length >= 3 }.distinct()
            }
            return all.filter { p ->
                (language == null || p.language == language) && Learn.suits(
                    mode,
                    p.original to p.translation.orEmpty(),
                    meanings[p.target].orEmpty(),
                    // Words from the other phrases, to make the wrong answers.
                    words[p.language].orEmpty().filter { it !in p.original },
                )
            }
        }
    }
}
