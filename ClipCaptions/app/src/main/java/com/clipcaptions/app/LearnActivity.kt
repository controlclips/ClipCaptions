package com.clipcaptions.app

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** Practise: your streak, which language, and the ways to practise your saved phrases. */
class LearnActivity : AppCompatActivity() {

    private lateinit var streak: TextView
    private lateinit var languages: ChipGroup
    private lateinit var modes: LinearLayout
    private lateinit var starters: View

    /** Only practise this language; null for all of them. */
    private var language: String? = null

    private class Mode(val mode: LearnMode, val icon: Int, val title: String, val about: String, val needs: String)

    private val all = listOf(
        Mode(LearnMode.CARDS, R.drawable.ic_cards, "Flashcards", "Read it, remember the meaning", "Save a phrase first"),
        Mode(LearnMode.QUIZ, R.drawable.ic_quiz, "Quiz", "Pick the right meaning", "Needs 3 phrases"),
        Mode(LearnMode.LISTEN, R.drawable.ic_volume, "Listening", "Hear it, then pick the meaning", "Needs 3 phrases"),
        Mode(LearnMode.GAP, R.drawable.ic_gap, "Missing word", "Fill the gap in the phrase", "Needs a few longer phrases"),
        Mode(LearnMode.BUILD, R.drawable.ic_build, "Word order", "Put the words in the right order", "Needs a phrase of 3 to 10 words"),
        Mode(LearnMode.SAY, R.drawable.ic_say, "Say it", "See the meaning, say it aloud, then check", "Save a phrase first"),
    )

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_learn)
        padForSystemBars(findViewById(R.id.root), 0, 0)
        streak = findViewById(R.id.streak)
        languages = findViewById(R.id.languages)
        modes = findViewById(R.id.modes)
        starters = findViewById(R.id.starters)
        language = savedInstanceState?.getString("language")
        starters.setOnClickListener { chooseStarters() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("language", language)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        MissingTranslations.fill(this) { if (!isDestroyed) refresh() }
    }

    override fun onDestroy() {
        MissingTranslations.release()
        super.onDestroy()
    }

    private fun refresh() {
        val now = StreakStore.now(this)
        streak.text = when {
            now.days == 0 -> "Practise today to start a streak."
            now.today == 0 -> "${days(now.days)} in a row. Practise today to keep it going."
            else -> "${days(now.days)} in a row · ${now.today} answered today"
        }
        showLanguages()
        modes.removeAllViews()
        for (m in all) modes.addView(row(m))
        val target = getSharedPreferences("settings", MODE_PRIVATE).getString("target", Starters.TARGET)
        starters.visibility = if (target == Starters.TARGET) View.VISIBLE else View.GONE
    }

    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    /** One chip per language saved, if there's more than one. */
    private fun showLanguages() {
        val codes = PhraseBook.all(this).filter { it.canPractise }.map { it.language }.distinct()
        if (language !in codes) language = null
        languages.removeAllViews()
        languages.visibility = if (codes.size > 1) View.VISIBLE else View.GONE
        for (code in listOf<String?>(null) + codes) {
            languages.addView(
                Chip(this).apply {
                    text = if (code == null) "All" else Languages.nameFor(code)
                    isCheckable = true
                    isChecked = code == language
                    setOnClickListener {
                        language = code
                        refresh()
                    }
                },
            )
        }
    }

    private fun row(m: Mode): View {
        val phrases = PracticeActivity.suitable(this, m.mode, language)
        val due = phrases.count { it.due <= System.currentTimeMillis() }
        val view = layoutInflater.inflate(R.layout.item_mode, modes, false)
        view.findViewById<ImageView>(R.id.modeIcon).setImageResource(m.icon)
        view.findViewById<TextView>(R.id.modeTitle).text = m.title
        view.findViewById<TextView>(R.id.modeAbout).text = if (phrases.isEmpty()) m.needs else m.about
        view.findViewById<TextView>(R.id.modeCount).text = if (due > 0) "$due due" else ""
        view.alpha = if (phrases.isEmpty()) 0.55f else 1f
        view.setOnClickListener {
            if (phrases.isEmpty()) {
                Toast.makeText(this, "${m.needs}. Starter phrases below can get you going.", Toast.LENGTH_LONG).show()
            } else {
                startActivity(
                    Intent(this, PracticeActivity::class.java)
                        .putExtra(PracticeActivity.EXTRA_MODE, m.mode.name)
                        .putExtra(PracticeActivity.EXTRA_LANGUAGE, language),
                )
            }
        }
        return view
    }

    private fun chooseStarters() {
        AlertDialog.Builder(this)
            .setTitle("Add 20 starter phrases")
            .setItems(Starters.languages.map { Languages.nameFor(it) }.toTypedArray()) { _, which -> addStarters(Starters.languages[which]) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addStarters(code: String) {
        val now = System.currentTimeMillis()
        val added = PhraseBook.addAll(this, Starters.forLanguage(code).map { (words, meaning) -> Phrase(words, meaning, code, Starters.TARGET, now) })
        val name = Languages.nameFor(code)
        Toast.makeText(this, if (added == 0) "You already have the $name starters." else "Added $added $name phrases.", Toast.LENGTH_SHORT).show()
        refresh()
    }
}
