package com.worlon.htmlviewer.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import com.worlon.htmlviewer.text.SyntaxColors
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.text.Token

data class EditorColors(
    val dark: Boolean,
    val text: Int,
    val lineNumbers: Int,
    val gutter: Int
)

/** What to color, for one state of the text. */
class Highlights(
    val version: Int,
    val tokens: List<Token> = emptyList(),
    val matches: List<Int> = emptyList(),
    val matchLength: Int = 0,
    /** Every match in the whole text, also outside the part that the field holds. */
    val all: List<Int> = emptyList(),
    val epoch: Int = 0
)

/**
 * The text area of the editor: Android's own text field, which stays quick with long files because it
 * lays out only the paragraph that changes, with line numbers beside it.
 */
@SuppressLint("ViewConstructor", "SetTextI18n")
class CodeEditor(
    context: Context,
    text: String,
    version: Int,
    selection: IntRange,
    /** How many lines of the file come before [text], when it is a part of a large one. */
    private val linesBefore: Int = 0
) : ScrollView(context) {

    /** Called for every change made here, but not for those made through [apply]. */
    var onEdit: (TextEdit) -> Unit = {}
    /** The offsets of the selection, and the line and column of its start, counted from 1. */
    var onCursor: (start: Int, end: Int, line: Int, column: Int) -> Unit = { _, _, _, _ -> }
    /** A key pressed together with Ctrl. Returns whether it did something. */
    var onShortcut: (keyCode: Int, shift: Boolean) -> Boolean = { _, _ -> false }

    private val field = Field(context)
    private var colors: EditorColors? = null
    private var highlights = Highlights(-1)
    private val colored = ArrayList<CharacterStyle>()
    private var coloredRange = IntRange.EMPTY

    init {
        isFillViewport = true
        isSaveEnabled = false
        addView(field, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        field.version = version
        field.show(text)
        field.setSelection(selection.first.coerceIn(0, text.length), selection.last.coerceIn(0, text.length))
        // Shows where a search or "Go to line" led to.
        if (selection.first > 0) post { reveal(selection.first.coerceAtMost(field.length())) }
        // Colors only what is near the screen, because each colored piece costs time.
        setOnScrollChangeListener { _, _, _, _, _ -> colorVisible() }
        field.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> colorVisible() }
    }

    fun setStyle(newColors: EditorColors, fontSize: Int, wordWrap: Boolean) {
        if (colors != newColors) {
            colors = newColors
            field.setTextColor(newColors.text)
            coloredRange = IntRange.EMPTY
            colorVisible()
        }
        field.setStyle(fontSize, wordWrap)
    }

    fun setHighlights(new: Highlights) {
        if (new === highlights) return
        highlights = new
        coloredRange = IntRange.EMPTY
        colorVisible()
    }

    /** Makes a change that did not come from the person's typing, such as an undo. */
    fun apply(edit: TextEdit) {
        field.applying = true
        try {
            field.text.replace(edit.start, edit.start + edit.removed.length, edit.inserted)
            field.setSelection(edit.start + edit.inserted.length)
        } finally {
            field.applying = false
        }
        reveal(edit.start + edit.inserted.length)
    }

    fun select(start: Int, end: Int) {
        field.setSelection(start, end)
        reveal(start)
    }

    fun focusText() = field.requestFocus()

    private fun reveal(offset: Int) {
        post {
            val layout = field.layout ?: return@post
            if (offset > field.length()) return@post
            field.bringPointIntoView(offset) // sideways
            val line = layout.getLineForOffset(offset)
            val margin = height / 4
            val top = field.totalPaddingTop
            field.requestRectangleOnScreen(
                Rect(0, layout.getLineTop(line) + top - margin, 1, layout.getLineBottom(line) + top + margin)
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The keyboard came up or the phone was turned.
        if (field.isFocused && oldh > 0) post {
            val layout = field.layout ?: return@post
            val line = layout.getLineForOffset(field.selectionStart.coerceAtLeast(0))
            val top = field.totalPaddingTop
            field.requestRectangleOnScreen(Rect(0, layout.getLineTop(line) + top, 1, layout.getLineBottom(line) + top))
        }
    }

    private fun colorVisible() {
        val layout = field.layout ?: return
        val style = colors ?: return
        // After a change the old colors move along with the text, until the new ones are here.
        if (highlights.version != field.version) return
        val top = scrollY - field.totalPaddingTop
        val from = layout.getLineStart(layout.getLineForVertical(top.coerceAtLeast(0)))
        val to = layout.getLineEnd(layout.getLineForVertical((top + height).coerceAtLeast(0)))
        if (from >= coloredRange.first && to <= coloredRange.last) return

        val text = field.text
        colored.forEach(text::removeSpan)
        colored.clear()

        val first = layout.getLineStart(layout.getLineForVertical((top - height).coerceAtLeast(0)))
        val last = layout.getLineEnd(layout.getLineForVertical((top + 2 * height).coerceAtLeast(0)))
        coloredRange = first..last

        fun color(what: CharacterStyle, start: Int, end: Int) {
            if (start >= end || end > text.length) return
            text.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            colored += what
        }

        val tokens = highlights.tokens
        var i = tokens.binarySearch { it.end.compareTo(first) }.let { if (it < 0) -it - 1 else it }
        while (i < tokens.size && tokens[i].start < last && colored.size < MAX_COLORED) {
            val token = tokens[i++]
            color(ForegroundColorSpan(SyntaxColors.of(token.type, style.dark)), token.start, token.end)
        }
        val matches = highlights.matches
        val length = highlights.matchLength
        i = matches.binarySearch { (it + length).compareTo(first) }.let { if (it < 0) -it - 1 else it }
        while (i < matches.size && matches[i] < last && colored.size < 2 * MAX_COLORED) {
            val start = matches[i++]
            color(BackgroundColorSpan(MATCH_COLOR), start, start + length)
            color(ForegroundColorSpan(MATCH_TEXT_COLOR), start, start + length)
        }
    }

    /** Knows on which line an offset is, by counting on from the last place it was asked about. */
    private class LineCounter {
        private var offset = 0
        private var line = 0

        fun lineAt(text: CharSequence, target: Int): Int {
            while (offset < target) if (text[offset++] == '\n') line++
            while (offset > target) if (text[--offset] == '\n') line--
            return line
        }

        fun reset() {
            offset = 0
            line = 0
        }
    }

    @SuppressLint("AppCompatCustomView")
    private inner class Field(context: Context) : EditText(context) {

        var applying = false

        /** Goes up with each change of the text. */
        var version = 0

        // Android calls some of the functions below before these have their values.
        private val cursorLines: LineCounter? = LineCounter()
        private val numberLines = LineCounter()
        private var lines = 1
        private var fontSize = 0
        private var wordWrap: Boolean? = null
        private val space = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 8f, resources.displayMetrics).toInt()
        private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        private val gutterPaint = Paint()
        private val clip = Rect()

        init {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            background = null
            includeFontPadding = false
            breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
            hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
            isSaveEnabled = false // the view model keeps the text; Android's own store is too small for it
            layoutDirection = LAYOUT_DIRECTION_LTR
            textDirection = TEXT_DIRECTION_LTR
            setLineSpacing(0f, 1.2f)
        }

        private val watcher = object : TextWatcher {
            private var removed = ""

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                // Counting on from here stays right, since nothing before it changes.
                cursorLines?.lineAt(s, start)
                numberLines.lineAt(s, start)
                removed = s.subSequence(start, start + count).toString()
            }

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                val inserted = s.subSequence(start, start + count).toString()
                lines += inserted.count { it == '\n' } - removed.count { it == '\n' }
                // Keyboards replace the whole word for each letter. Only what differs counts.
                val edit = TextEdit.between(removed, inserted) ?: return
                version++
                updateGutter()
                if (!applying) onEdit(edit.copy(start = start + edit.start))
            }

            override fun afterTextChanged(s: Editable) = reportCursor()
        }

        fun show(text: String) {
            setText(text, BufferType.EDITABLE)
            cursorLines?.reset()
            numberLines.reset()
            lines = text.count { it == '\n' } + 1
            updateGutter()
            addTextChangedListener(watcher)
        }

        fun setStyle(newFontSize: Int, newWordWrap: Boolean) {
            if (fontSize != newFontSize) {
                fontSize = newFontSize
                setTextSize(TypedValue.COMPLEX_UNIT_SP, newFontSize.toFloat())
                numberPaint.textSize = textSize
                updateGutter()
            }
            if (wordWrap != newWordWrap) {
                wordWrap = newWordWrap
                setHorizontallyScrolling(!newWordWrap)
                if (newWordWrap) scrollTo(0, scrollY)
            }
            numberPaint.color = colors?.lineNumbers ?: numberPaint.color
            gutterPaint.color = colors?.gutter ?: gutterPaint.color
            invalidate()
        }

        private fun gutterWidth() = paddingLeft - space

        private fun updateGutter() {
            numberPaint.textSize = textSize
            val digits = (linesBefore + lines).toString().length.coerceAtLeast(2)
            val left = numberPaint.measureText("0".repeat(digits)).toInt() + 3 * space
            if (left != paddingLeft) setPadding(left, space, space, space)
        }

        private fun reportCursor() = onSelectionChanged(selectionStart, selectionEnd)

        override fun onSelectionChanged(start: Int, end: Int) {
            super.onSelectionChanged(start, end)
            val counter = cursorLines ?: return
            val content: CharSequence = text ?: return
            if (start < 0 || start > content.length) return
            val line = counter.lineAt(content, start)
            var lineStart = start
            while (lineStart > 0 && content[lineStart - 1] != '\n') lineStart--
            onCursor(start, end, line + 1, start - lineStart + 1)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val layout = layout ?: return
            val content: CharSequence = text ?: return
            if (!canvas.getClipBounds(clip)) return
            // Drawn at the left edge of the view, also when a long line is scrolled sideways.
            val left = scrollX.toFloat()
            val right = left + gutterWidth()
            canvas.drawRect(left, clip.top.toFloat(), right, clip.bottom.toFloat(), gutterPaint)
            val offset = totalPaddingTop
            val last = layout.getLineForVertical((clip.bottom - offset).coerceAtLeast(0))
            for (i in layout.getLineForVertical((clip.top - offset).coerceAtLeast(0))..last) {
                val start = layout.getLineStart(i)
                if (start > 0 && content[start - 1] != '\n') continue // a wrapped line goes on
                val number = (linesBefore + numberLines.lineAt(content, start) + 1).toString()
                canvas.drawText(number, right - space, (layout.getLineBaseline(i) + offset).toFloat(), numberPaint)
            }
        }

        override fun onTextContextMenuItem(id: Int): Boolean = when (id) {
            // Colors and fonts from elsewhere have no place in a text file.
            android.R.id.paste -> super.onTextContextMenuItem(android.R.id.pasteAsPlainText)
            android.R.id.undo -> onShortcut(KeyEvent.KEYCODE_Z, false)
            android.R.id.redo -> onShortcut(KeyEvent.KEYCODE_Z, true)
            else -> super.onTextContextMenuItem(id)
        }

        override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
            (event.isCtrlPressed && onShortcut(keyCode, event.isShiftPressed)) || super.onKeyShortcut(keyCode, event)
    }

    private companion object {
        const val MAX_COLORED = 3_000
        const val MATCH_COLOR = 0xFFFFF176.toInt()
        const val MATCH_TEXT_COLOR = 0xFF000000.toInt()
    }
}
