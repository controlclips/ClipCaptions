package com.clipcaptions.app

import android.os.Bundle
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity

/** Recently heard: the last captions shown, so you can save the ones you swiped past. */
class HeardActivity : AppCompatActivity() {

    private lateinit var list: ListView
    private lateinit var empty: View
    private lateinit var clear: View
    private val adapter = Adapter()
    private var lines: List<Heard> = emptyList()

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_heard)
        padForSystemBars(findViewById(R.id.root), dp(20f), dp(24f))
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)
        clear = findViewById(R.id.clear)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> toggle(lines[position]) }
        clear.setOnClickListener {
            HeardLog.clear()
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        MissingTranslations.release()
        super.onDestroy()
    }

    private fun refresh() {
        lines = HeardLog.all()
        empty.visibility = if (lines.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        clear.visibility = list.visibility
        adapter.notifyDataSetChanged()
    }

    /** Saves the line, or takes it out of My phrases again. */
    private fun toggle(line: Heard) {
        val saved = PhraseBook.find(this, line.original, line.language)
        if (saved != null) {
            PhraseBook.remove(this, saved.savedAt)
        } else {
            PhraseBook.add(this, Phrase(line.original, line.translation, line.language, line.target, System.currentTimeMillis()))
            if (line.translation == null) MissingTranslations.fill(this) {}
        }
        adapter.notifyDataSetChanged()
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = lines.size
        override fun getItem(position: Int) = lines[position]
        override fun getItemId(position: Int) = lines[position].key

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val line = lines[position]
            val row = convertView ?: layoutInflater.inflate(R.layout.item_phrase, parent, false)
            row.findViewById<TextView>(R.id.phraseMain).text = line.translation ?: line.original
            row.findViewById<TextView>(R.id.phraseOriginal).apply {
                text = line.original
                visibility = if (line.translation != null) View.VISIBLE else View.GONE
            }
            val ago = DateUtils.getRelativeTimeSpanString(line.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            row.findViewById<TextView>(R.id.phraseInfo).text = "${Languages.nameFor(line.language)} · $ago"
            val saved = PhraseBook.find(this@HeardActivity, line.original, line.language) != null
            row.findViewById<ImageButton>(R.id.phraseListen).apply {
                setImageResource(if (saved) R.drawable.ic_star_filled else R.drawable.ic_star)
                contentDescription = if (saved) "Saved. Tap to remove" else "Save this phrase"
                setOnClickListener { toggle(line) }
            }
            return row
        }
    }
}
