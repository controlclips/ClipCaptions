package com.clipcaptions.app

import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/**
 * Practise: your saved phrases as flashcards. Read (or listen to) the phrase, remember what it means,
 * show the answer, then say whether you knew it. [Practice] decides when each phrase comes back.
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
        // Answers are saved as you go, so leaving (or turning the phone) carries on with what's left.
        session = Practice.Session(PhraseBook.due(this).take(Practice.SESSION_SIZE).map { it.savedAt })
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
        question.text = phrase.original
        listen.visibility = View.VISIBLE
        divider.visibility = View.INVISIBLE
        answer.text = getString(R.string.practise_prompt)
        answer.setTextColor(getColor(R.color.cc_muted))
        answers.visibility = View.GONE
        show.visibility = View.VISIBLE
        show.setText(R.string.show_answer)
        show.setOnClickListener { showAnswer(phrase) }
    }

    private fun showAnswer(phrase: Phrase) {
        divider.visibility = View.VISIBLE
        answer.text = phrase.translation
        answer.setTextColor(getColor(R.color.cc_ink))
        show.visibility = View.GONE
        answers.visibility = View.VISIBLE
    }

    private fun answered(knew: Boolean) {
        val key = session.current ?: return
        val missedBefore = session.missedBefore(key)
        PhraseBook.update(this, key) {
            val next = Practice.answer(it.step, knew, missedBefore, System.currentTimeMillis())
            it.copy(step = next.step, due = next.due)
        }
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
        show.visibility = View.VISIBLE
        answer.setTextColor(getColor(R.color.cc_muted))
        val left = PhraseBook.due(this).size
        when {
            session.total > 0 -> {
                question.text = "Well done!"
                answer.text = "You knew ${session.firstTime} of ${session.total} first time. " +
                    "The ones you missed come back tomorrow, the rest a little later each time."
            }
            PhraseBook.all(this).any { it.canPractise } -> {
                question.text = getString(R.string.practise_done)
                answer.text = "Your phrases come back when it's time to see them again. Save more with ☆ while you watch."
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
}
