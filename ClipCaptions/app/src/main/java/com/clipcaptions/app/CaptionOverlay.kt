package com.clipcaptions.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * The floating caption box drawn over other apps. Drag it up or down; tap ✕ to stop.
 * Each line shows its translation when there is one, otherwise the words as heard, straight away:
 * nothing waits for a translation. All methods must be called on the main thread.
 *
 * Tapping a caption, or ☆, saves it to My phrases with an Undo; saved captions show a ★. ☆ still
 * works after a swipe: it saves the last thing heard. A sentence saved while it's still being spoken
 * (or before its other pieces arrive) is kept up to date until the whole of it is in.
 *
 * With "Hide translations until I tap" on, captions show the words as spoken: the first tap shows the
 * meaning, and the next one saves it. ☆ always saves.
 *
 * The box remembers where you last dragged it, and uses the caption size chosen in the app.
 */
class CaptionOverlay(
    private val context: Context,
    initialLabel: String,
    private val events: Events,
) {

    /** What the caption service does for the box. Saving returns the phrase's key, or null if you already have it. */
    interface Events {
        fun onClose()

        /** You touched the screen outside the box (Android doesn't say where), which helps spot swipes. */
        fun onScreenTouched()

        /** A finished line, for "Recently heard", and what happens to it afterwards. */
        fun onHeard(id: Int, original: String)
        fun onHeardTranslation(id: Int, translated: String)
        fun onHeardMerged(ids: List<Int>, keepId: Int, original: String, translated: String)
        fun onHeardWrong(ids: List<Int>)

        fun onSaveLive(original: String): Long?
        fun onSaveLine(id: Int): Long?
        fun onSaveLast(): Long?
        fun canSaveLast(): Boolean
        fun onSavedChanged(key: Long, original: String, translated: String?)
        fun onUnsave(key: Long)
    }

    // savedKey: the phrase in My phrases that this line is, if it's been saved.
    private class Line(val id: Int, val original: String, val awaiting: Boolean, var translated: String?, var savedKey: Long? = null) {
        /** With translations hidden: you've tapped to see this one. */
        var revealed = false
    }

    private val windowManager: WindowManager = context.getSystemService(WindowManager::class.java)
    private val lines = ArrayList<Line>()
    private var nextId = 1
    private var label = initialLabel
    private var liveOriginal = ""
    private var liveAwaiting = false
    private var liveTranslated: String? = null
    private var liveSavedKey: Long? = null
    private var liveRevealed = false

    // Where each caption ends in the main text, to tell which one was tapped. The live sentence is LIVE.
    private val spots = ArrayList<Pair<Int, Int>>()
    private var status: String? = null
    private var hintToken = 0
    private var tipShown = false

    // After a swipe to another video the box shrinks to its header until new words arrive.
    private var cleared = false

    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private lateinit var root: FrameLayout
    private lateinit var labelView: TextView
    private lateinit var saveView: ImageView
    private lateinit var mainText: TextView
    private lateinit var originalText: TextView
    private lateinit var hintText: TextView
    private lateinit var params: WindowManager.LayoutParams
    private var shown = false

    private val white = Color.WHITE
    private val olderWhite = Color.argb(190, 255, 255, 255)
    private val dimWhite = Color.argb(165, 255, 255, 255)
    private val amber = Color.rgb(255, 194, 61)
    private val originalBlue = Color.rgb(176, 190, 240)
    private val font: Typeface = try {
        context.resources.getFont(R.font.atkinson)
    } catch (e: Exception) {
        Typeface.DEFAULT
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    /** ☆ and ✕: a small icon with room around it to tap. */
    private fun headerButton(icon: Int, description: String) = ImageView(context).apply {
        setImageDrawable(context.getDrawable(icon))
        setColorFilter(white)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(11f), dp(9f), dp(11f), dp(9f))
        contentDescription = description
        isClickable = true
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    fun show() {
        if (shown) return

        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(8f), dp(10f), dp(16f))
            background = GradientDrawable().apply {
                cornerRadius = dp(22f).toFloat()
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(Color.argb(236, 26, 33, 72), Color.argb(232, 12, 15, 32))
                // A faint edge, so the box stands out over dark videos too.
                setStroke(dp(1f), Color.argb(46, 255, 255, 255))
            }
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labelView = TextView(context).apply {
            text = label
            setTextColor(amber)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = 0.06f
            typeface = Typeface.create(font, Typeface.BOLD)
        }
        saveView = headerButton(R.drawable.ic_star, "Save this phrase")
        saveView.setOnClickListener { saveCurrent() }
        val closeView = headerButton(R.drawable.ic_close, "Stop captions")
        closeView.setOnClickListener { events.onClose() }
        header.addView(labelView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(saveView, LinearLayout.LayoutParams(dp(44f), dp(40f)))
        header.addView(closeView, LinearLayout.LayoutParams(dp(44f), dp(40f)))

        val (mainSize, originalSize) = CaptionSize.fromKey(prefs.getString("caption_size", null)).sp
        mainText = TextView(context).apply {
            setTextColor(white)
            typeface = font
            setTextSize(TypedValue.COMPLEX_UNIT_SP, mainSize)
            setLineSpacing(0f, 1.12f)
            setPadding(0, 0, dp(6f), 0)
        }
        originalText = TextView(context).apply {
            setTextColor(originalBlue)
            typeface = font
            setTextSize(TypedValue.COMPLEX_UNIT_SP, originalSize)
            setPadding(0, dp(6f), dp(6f), 0)
            visibility = View.GONE
        }
        hintText = TextView(context).apply {
            setTextColor(amber)
            typeface = font
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(8f), dp(6f), 0)
            visibility = View.GONE
        }

        val fullWidth = LinearLayout.LayoutParams.MATCH_PARENT
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        box.addView(header, LinearLayout.LayoutParams(fullWidth, wrap))
        box.addView(mainText, LinearLayout.LayoutParams(fullWidth, wrap))
        box.addView(originalText, LinearLayout.LayoutParams(fullWidth, wrap))
        box.addView(hintText, LinearLayout.LayoutParams(fullWidth, wrap))

        root = FrameLayout(context).apply {
            setPadding(dp(12f), 0, dp(12f), 0)
            addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val screen = context.resources.displayMetrics.heightPixels
            y = prefs.getInt("box_y", (screen * 0.16f).toInt()).coerceIn(0, (screen * 0.85f).toInt())
        }

        // Drag the box up and down. Touches outside it go straight to the app underneath.
        var downRawY = 0f
        var downY = 0
        var dragged = false
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> events.onScreenTouched()
                MotionEvent.ACTION_DOWN -> {
                    downRawY = event.rawY
                    downY = params.y
                    dragged = false
                }
                MotionEvent.ACTION_MOVE -> {
                    // A finger is never quite still: only a real move drags the box.
                    if (!dragged && abs(event.rawY - downRawY) < slop) return@setOnTouchListener true
                    dragged = true
                    val maxY = (context.resources.displayMetrics.heightPixels - root.height).coerceAtLeast(0)
                    params.y = (downY + (event.rawY - downRawY)).toInt().coerceIn(0, maxY)
                    windowManager.updateViewLayout(root, params)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val quick = event.eventTime - event.downTime < TAP_MS
                    if (!dragged && quick && event.actionMasked == MotionEvent.ACTION_UP) tapped(event.rawX, event.rawY)
                    if (params.y != downY) prefs.edit().putInt("box_y", params.y).apply()
                }
            }
            true
        }

        windowManager.addView(root, params)
        shown = true
        render()
    }

    fun remove() {
        if (!shown) return
        try {
            windowManager.removeView(root)
        } catch (ignored: Exception) {
        }
        shown = false
    }

    /** A tap on the box: saves the caption under the finger. */
    private fun tapped(rawX: Float, rawY: Float) {
        if (inside(originalText, rawX, rawY)) {
            val newest = lines.lastOrNull()
            when {
                liveOriginal.isNotEmpty() -> if (!revealLive()) saveLive()
                newest != null -> if (!reveal(newest)) saveLine(newest)
            }
            return
        }
        if (!inside(mainText, rawX, rawY) || spots.isEmpty()) return
        val at = IntArray(2)
        mainText.getLocationOnScreen(at)
        val offset = mainText.getOffsetForPosition(rawX - at[0], rawY - at[1])
        val id = (spots.firstOrNull { offset <= it.first } ?: spots.last()).second
        if (id == LIVE) {
            if (!revealLive()) saveLive()
        } else {
            lines.firstOrNull { it.id == id }?.let { if (!reveal(it)) saveLine(it) }
        }
    }

    // ---- "Hide translations until I tap" ----

    private val guessing get() = prefs.getBoolean(PREF_GUESS, false)

    /** Whether the line has a meaning to guess, or will have when its translation is ready. */
    private fun isHidden(line: Line): Boolean {
        if (line.revealed || !guessing) return false
        val translated = line.translated ?: return line.awaiting
        return HeardLog.real(line.original, translated) != null
    }

    private fun isLiveHidden() = guessing && !liveRevealed && liveAwaiting

    /** Shows the line's meaning. False if it was already showing. */
    private fun reveal(line: Line): Boolean {
        if (!isHidden(line)) return false
        line.revealed = true
        render()
        return true
    }

    /** The same for the sentence still being spoken: the rest of it then shows translated too. */
    private fun revealLive(): Boolean {
        if (!isLiveHidden()) return false
        liveRevealed = true
        render()
        return true
    }

    private fun inside(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val at = IntArray(2)
        view.getLocationOnScreen(at)
        return rawX >= at[0] && rawX <= at[0] + view.width && rawY >= at[1] && rawY <= at[1] + view.height
    }

    /** ☆: the sentence being spoken, or else the last line, or else the last thing heard before a swipe. */
    private fun saveCurrent() {
        val last = lines.lastOrNull()
        when {
            liveOriginal.isNotEmpty() -> saveLive()
            last != null -> saveLine(last)
            events.canSaveLast() -> saved(events.onSaveLast())
            else -> flashHint("Nothing heard yet. Tap a caption to save it.")
        }
    }

    private fun saveLive() {
        if (liveSavedKey != null) return flashHint("Already in My phrases.")
        // The live translation can be a few words behind, so the phrase gets a fresh one.
        val key = events.onSaveLive(liveOriginal)
        liveSavedKey = key
        saved(key)
    }

    private fun saveLine(line: Line) {
        if (line.savedKey != null) return flashHint("Already in My phrases.")
        val key = events.onSaveLine(line.id)
        line.savedKey = key
        saved(key)
    }

    /** Says the phrase was saved, and offers to undo it. */
    private fun saved(key: Long?) {
        if (key == null) return flashHint("Already in My phrases.")
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        render()
        flashAction("★ Saved to My phrases. Tap here to undo.") {
            events.onUnsave(key)
            // By now the sentence may have finished, or joined another line.
            if (liveSavedKey == key) liveSavedKey = null
            lines.forEach { if (it.savedKey == key) it.savedKey = null }
            render()
        }
        saveView.setImageDrawable(context.getDrawable(R.drawable.ic_star_filled))
        saveView.setColorFilter(amber)
        saveView.postDelayed({
            saveView.setImageDrawable(context.getDrawable(R.drawable.ic_star))
            saveView.setColorFilter(white)
        }, 1200L)
    }

    /** The small heading, such as "SPANISH → ENGLISH". */
    fun setLabel(text: String) {
        label = text
        if (shown) labelView.text = text
    }

    /**
     * Removes all captions, for when you move on to another video. [wrong] is for words that were heard
     * in the wrong language: those are forgotten; otherwise they stay in "Recently heard".
     */
    fun clearCaptions(wrong: Boolean = false) {
        if (wrong) {
            events.onHeardWrong(lines.map { it.id })
        } else if (liveOriginal.length >= MIN_HEARD) {
            // Swiped away mid-sentence: keep what was said so far.
            events.onHeard(nextId++, liveOriginal)
        }
        lines.clear()
        liveSavedKey = null
        liveRevealed = false
        liveOriginal = ""
        liveAwaiting = false
        liveTranslated = null
        status = null
        cleared = true
        render()
    }

    /** Placeholder shown before any words arrive, such as "Loading the speech model…". */
    fun setStatus(text: String?) {
        status = text
        if (text != null) cleared = false
        render()
    }

    /** A warning under the captions that stays until changed. Pass null to clear it. */
    fun setHint(text: String?) {
        hintToken++
        showHint(text)
    }

    /** A note under the captions that disappears after a few seconds. */
    fun flashHint(text: String) {
        if (!shown) return
        val token = ++hintToken
        showHint(text)
        root.postDelayed({ if (token == hintToken) showHint(null) }, 6000L)
    }

    private fun showHint(text: String?) {
        if (!shown) return
        hintText.text = text ?: ""
        hintText.visibility = if (text == null) View.GONE else View.VISIBLE
        hintText.setOnClickListener(null)
        hintText.isClickable = false
    }

    /** A note under the captions that does something when tapped, and disappears after a few seconds. */
    fun flashAction(text: String, onTap: () -> Unit) {
        if (!shown) return
        val token = ++hintToken
        showHint(text)
        hintText.isClickable = true
        hintText.setOnClickListener {
            showHint(null)
            onTap()
        }
        root.postDelayed({ if (token == hintToken) showHint(null) }, 10_000L)
    }

    /**
     * The sentence still being spoken. Pass "" to clear it. While new words arrive, the previous
     * translation stays on screen until the updated one is ready, so the text doesn't flicker.
     */
    fun setLive(original: String, awaitingTranslation: Boolean) {
        if (original.isEmpty()) {
            liveSavedKey = null
            liveRevealed = false
            liveOriginal = ""
            liveAwaiting = false
            liveTranslated = null
        } else {
            liveOriginal = original
            liveAwaiting = awaitingTranslation
            cleared = false
        }
        render()
    }

    fun setLiveTranslation(translated: String) {
        if (liveOriginal.isEmpty()) return
        liveTranslated = translated
        render()
    }

    /** Adds a finished sentence and returns its id, for attaching the translation later. */
    fun addLine(original: String, awaitingTranslation: Boolean): Int {
        val savedKey = liveSavedKey
        liveSavedKey = null
        val line = Line(nextId++, original, awaitingTranslation, null, savedKey)
        line.revealed = liveRevealed
        liveRevealed = false
        events.onHeard(line.id, original)
        lines.add(line)
        while (lines.size > 2) lines.removeAt(0)
        liveOriginal = ""
        liveAwaiting = false
        liveTranslated = null
        status = null
        cleared = false
        render()
        // Saved partway through this sentence: now keep all of it.
        if (savedKey != null) events.onSavedChanged(savedKey, original, null)
        showTip()
        return line.id
    }

    /**
     * Replaces the lines [ids] (pieces of speech that belong together) with one line holding all their
     * words and the translation of them together, where the first of them still is. The new line keeps
     * that line's id, so a later piece can join it too. Does nothing if they've all scrolled away.
     */
    fun mergeLines(ids: List<Int>, original: String, translated: String) {
        val at = lines.indexOfFirst { it.id in ids }
        if (at < 0) return
        val keepId = lines[at].id
        val savedKeys = lines.filter { it.id in ids }.mapNotNull { it.savedKey }
        val savedKey = savedKeys.firstOrNull()
        val revealed = lines.any { it.id in ids && it.revealed }
        lines.removeAll { it.id in ids }
        lines.add(at, Line(keepId, original, false, translated, savedKey).also { it.revealed = revealed })
        events.onHeardMerged(ids, keepId, original, translated)
        render()
        // One sentence is one phrase, even if two pieces of it were saved.
        savedKeys.drop(1).forEach { events.onUnsave(it) }
        if (savedKey != null) events.onSavedChanged(savedKey, original, translated)
    }

    fun setTranslation(id: Int, translated: String) {
        events.onHeardTranslation(id, translated)
        val line = lines.firstOrNull { it.id == id } ?: return
        line.translated = translated
        render()
    }

    /** The first few times, says that captions can be tapped. */
    private fun showTip() {
        val guess = guessing
        val counter = if (guess) "guess_tips" else "tap_tips"
        val times = prefs.getInt(counter, 0)
        if (times >= 3 || tipShown || hintText.visibility == View.VISIBLE) return
        tipShown = true
        prefs.edit().putInt(counter, times + 1).apply()
        flashHint(if (guess) "Tip: tap a caption to see what it means. Tap again to save it." else "Tip: tap a caption to save it.")
    }

    private fun render() {
        if (!shown) return
        val text = SpannableStringBuilder()
        spots.clear()

        // Words appear the moment they're heard; their translation replaces them when it's ready.
        lines.forEachIndexed { index, line ->
            val shownText = line.translated?.takeUnless { isHidden(line) } ?: line.original
            if (text.isNotEmpty()) text.append('\n')
            val isNewest = index == lines.lastIndex && liveOriginal.isEmpty()
            if (line.savedKey != null) text.appendColored("★ ", amber)
            text.appendColored(shownText, if (isNewest) white else olderWhite)
            spots += text.length to line.id
        }

        if (liveOriginal.isNotEmpty()) {
            val liveText = liveTranslated?.takeUnless { isLiveHidden() } ?: liveOriginal
            if (text.isNotEmpty()) text.append('\n')
            if (liveSavedKey != null) text.appendColored("★ ", amber)
            text.appendColored(liveText, dimWhite)
            spots += text.length to LIVE
        }

        if (text.isEmpty() && !cleared) text.appendColored(status ?: "Listening…", dimWhite)
        mainText.text = text
        mainText.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE

        // Under a translation, show the words as heard in small print (not while the words
        // themselves are still showing in the main text).
        val source: String
        val isTranslated: Boolean
        if (liveOriginal.isNotEmpty()) {
            source = liveOriginal
            isTranslated = liveTranslated != null && !isLiveHidden()
        } else {
            val last = lines.lastOrNull()
            source = last?.original ?: ""
            isTranslated = last?.translated != null && !isHidden(last)
        }
        val newest = lines.lastOrNull()
        if (isTranslated && source.isNotEmpty()) {
            originalText.text = source
            originalText.visibility = View.VISIBLE
        } else if (liveOriginal.isEmpty() && newest?.translated != null && isHidden(newest)) {
            originalText.text = "Tap to see the meaning"
            originalText.visibility = View.VISIBLE
        } else {
            originalText.visibility = View.GONE
        }
    }

    private fun SpannableStringBuilder.appendColored(value: String, color: Int) {
        val start = length
        append(value)
        setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    companion object {
        /** The "Hide translations until I tap" setting. */
        const val PREF_GUESS = "guess_first"

        /** Stands for the sentence still being spoken, which has no id yet. */
        private const val LIVE = -1

        /** Anything held longer than this isn't a tap. */
        private const val TAP_MS = 400L

        /** Fewer letters than this isn't worth keeping when you swipe away. */
        private const val MIN_HEARD = 8
    }
}

/** The caption size setting: main text and small original text, in sp. */
enum class CaptionSize(val key: String, val label: String, val sp: Pair<Float, Float>) {
    SMALL("small", "Small", 16f to 12f),
    MEDIUM("medium", "Medium", 20f to 14f),
    LARGE("large", "Large", 25f to 17f),
    ;

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}
