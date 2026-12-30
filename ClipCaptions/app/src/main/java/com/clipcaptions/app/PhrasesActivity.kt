package com.clipcaptions.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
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
        practise.setOnClickListener { startActivity(Intent(this, LearnActivity::class.java)) }
        findViewById<View>(R.id.heard).setOnClickListener { startActivity(Intent(this, HeardActivity::class.java)) }
        findViewById<View>(R.id.share).setOnClickListener { shareAll() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        MissingTranslations.fill(this) { if (!isDestroyed) refresh() }
    }

    override fun onStop() {
        speaker.stop()
        super.onStop()
    }

    override fun onDestroy() {
        speaker.close()
        MissingTranslations.release()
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
        adapter.notifyDataSetChanged()
    }

    private fun choose(phrase: Phrase) {
        AlertDialog.Builder(this)
            .setTitle(phrase.translation ?: phrase.original)
            .setItems(arrayOf("Word by word", "Copy", "Delete")) { _, which ->
                when (which) {
                    0 -> showWords(phrase)
                    1 -> copy(PhraseBook.asText(listOf(phrase)))
                    else -> confirmDelete(phrase)
                }
            }
            .show()
    }

    /** Each word with its own meaning; tap one to hear it. */
    private fun showWords(phrase: Phrase) {
        val words = Learn.words(phrase.original).map { Learn.clean(it) }.distinctBy { it.lowercase() }.take(30)
        val rows = ArrayAdapter(this, android.R.layout.simple_list_item_1, ArrayList(words))
        val translator = if (phrase.language == phrase.target) null else MissingTranslations.onPhone(this, phrase.language, phrase.target)
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (translator != null) "Word by word (tap to hear)" else "Words (tap to hear)")
            .setAdapter(rows, null)
            .setPositiveButton("Close", null)
            .setOnDismissListener { translator?.close() }
            .show()
        // Set here, so a tap doesn't close the list.
        dialog.listView.setOnItemClickListener { _, _, position, _ -> speaker.speak(words[position], phrase.language) }
        if (translator == null) return
        val shown = words.toMutableList()
        words.forEachIndexed { i, word ->
            translator.translate(word).addOnSuccessListener { meaning ->
                // The translator writes sentences: take off the capital and full stop it adds.
                val tidy = meaning.trim().trimEnd('.', '。').let { if (word.first().isLowerCase() || i == 0) it.replaceFirstChar { c -> c.lowercase() } else it }
                shown[i] = "$word  –  $tidy"
                if (dialog.isShowing) {
                    rows.clear()
                    rows.addAll(shown)
                }
            }
        }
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
