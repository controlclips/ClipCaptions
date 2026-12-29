package com.clipcaptions.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import java.text.DateFormat
import java.util.Date

/** The phrases saved with ☆ on the caption box: translation, words as heard, language and date. */
class PhrasesActivity : AppCompatActivity() {

    private lateinit var heading: TextView
    private lateinit var note: View
    private lateinit var actions: View
    private lateinit var practise: View
    private lateinit var empty: View
    private lateinit var list: ListView
    private lateinit var speaker: PhraseSpeaker
    private val adapter = Adapter()
    private var phrases: List<Phrase> = emptyList()
    private var filledIn = false

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_phrases)
        padForSystemBars(findViewById(R.id.root), dp(20f), dp(24f))
        heading = findViewById(R.id.heading)
        note = findViewById(R.id.note)
        actions = findViewById(R.id.actions)
        practise = findViewById(R.id.practise)
        empty = findViewById(R.id.empty)
        list = findViewById(R.id.list)
        speaker = PhraseSpeaker(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> choose(phrases[position]) }
        practise.setOnClickListener { startActivity(Intent(this, PracticeActivity::class.java)) }
        findViewById<View>(R.id.share).setOnClickListener { shareAll() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        fillMissingTranslations()
    }

    override fun onStop() {
        speaker.stop()
        super.onStop()
    }

    override fun onDestroy() {
        speaker.close()
        // Give back the memory the translator used, unless captions are using it.
        if (filledIn && !CaptionService.isRunning) MozEngines.releaseAll()
        super.onDestroy()
    }

    private fun refresh() {
        phrases = PhraseBook.all(this)
        val none = phrases.isEmpty()
        heading.text = getString(R.string.my_phrases)
        empty.visibility = if (none) View.VISIBLE else View.GONE
        note.visibility = if (none) View.GONE else View.VISIBLE
        actions.visibility = if (none) View.GONE else View.VISIBLE
        list.visibility = if (none) View.GONE else View.VISIBLE
        practise.isEnabled = phrases.any { it.canPractise }
        adapter.notifyDataSetChanged()
    }

    /** Phrases saved without a translation (older versions did this) get one, if it's on the phone. */
    private fun fillMissingTranslations() {
        val packs = TranslationPacks.known(this)
        val translators = HashMap<String, CaptionTranslator?>()
        val missing = phrases.filter { it.translation == null && it.language.isNotEmpty() && it.language != it.target }.take(50)
        var waiting = 0
        var changed = false
        fun finished() {
            if (waiting > 0) return
            translators.values.forEach { it?.close() }
            if (changed && !isDestroyed) refresh()
        }
        val ready = missing.mapNotNull { p ->
            val tr = translators.getOrPut("${p.language}>${p.target}") { CaptionTranslator.create(this, p.language, p.target) }
            // Never start a download from here.
            val onPhone = tr != null && (tr.usesMozilla || listOf(p.language, p.target).all { it == "en" || it in packs })
            if (tr != null && onPhone) p to tr else null
        }
        if (ready.isEmpty()) return finished()
        filledIn = true
        waiting = ready.size
        for ((phrase, tr) in ready) {
            PhraseBook.fillTranslation(this, phrase.savedAt, tr) { worked ->
                changed = changed || worked
                waiting--
                finished()
            }
        }
    }

    private fun choose(phrase: Phrase) {
        AlertDialog.Builder(this)
            .setTitle(phrase.translation ?: phrase.original)
            .setItems(arrayOf("Copy", "Delete")) { _, which ->
                if (which == 0) copy(PhraseBook.asText(listOf(phrase))) else confirmDelete(phrase)
            }
            .show()
    }

    private fun confirmDelete(phrase: Phrase) {
        AlertDialog.Builder(this)
            .setMessage("Delete this phrase?")
            .setPositiveButton("Delete") { _, _ ->
                PhraseBook.remove(this, phrase.savedAt)
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Phrase", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun shareAll() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "My Clip Captions phrases")
            putExtra(Intent.EXTRA_TEXT, PhraseBook.asText(phrases))
        }
        startActivity(Intent.createChooser(send, "Share your phrases"))
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = phrases.size
        override fun getItem(position: Int) = phrases[position]
        override fun getItemId(position: Int) = phrases[position].savedAt

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val p = phrases[position]
            val row = convertView ?: layoutInflater.inflate(R.layout.item_phrase, parent, false)
            val translated = !p.translation.isNullOrBlank() && p.translation != p.original
            row.findViewById<TextView>(R.id.phraseMain).text = if (translated) p.translation else p.original
            row.findViewById<TextView>(R.id.phraseOriginal).apply {
                text = p.original
                visibility = if (translated) View.VISIBLE else View.GONE
            }
            val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(p.savedAt))
            val learned = if (p.step >= Practice.TOP_STEP) " · Learned" else ""
            row.findViewById<TextView>(R.id.phraseInfo).text = "${Languages.nameFor(p.language)} · $date$learned"
            row.findViewById<View>(R.id.phraseListen).setOnClickListener { speaker.speak(p.original, p.language) }
            return row
        }
    }
}
