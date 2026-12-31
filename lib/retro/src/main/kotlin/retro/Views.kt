package retro

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.text.InputType
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun row(c: Context) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

/** Adds a child with a size in units (or MATCH/WRAP), a weight and margins in units. */
fun <V : View> LinearLayout.add(v: V, w: Number = MATCH, h: Number = WRAP, weight: Float = 0f, l: Number = 0, t: Number = 0, r: Number = 0, b: Number = 0): V {
    fun size(n: Number) = if (n.toFloat() < 0) n.toInt() else u(n)
    addView(v, LinearLayout.LayoutParams(size(w), size(h), weight).apply { setMargins(u(l), u(t), u(r), u(b)) })
    return v
}

fun View.pad(h: Number, v: Number = h) = setPadding(u(h), u(v), u(h), u(v))

/** What people read (names, headlines, tasks) is in the sans; labels, numbers and keys are in the mono. */
fun sans(c: Context, s: CharSequence, size: Number = 15, color: Int = Theme.ink, bold: Boolean = false) = TextView(c).apply {
    typeface = if (bold) Theme.sansMedium else Theme.sans
    paint.textSize = u(size).toFloat(); includeFontPadding = false
    setTextColor(color); text = s
}

fun mono(c: Context, s: CharSequence, size: Number = 13, color: Int = Theme.ink, bold: Boolean = false) = TextView(c).apply {
    typeface = if (bold) Theme.monoBold else Theme.mono
    paint.textSize = u(size).toFloat(); paint.isFakeBoldText = bold; paint.letterSpacing = -.02f
    includeFontPadding = false
    setTextColor(color); text = s
}

fun TextView.oneLine() = apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

/** Border, ground and the hard shadow of a boxed key. */
class BoxDrawable(private val ground: Int, private val border: Int, private val line: Float = 1f, private val shadow: Float = 0f) : Drawable() {
    private val p = Paint()
    override fun draw(c: Canvas) {
        val b = bounds; val s = u(shadow); val l = maxOf(1, u(line))
        if (s > 0) { p.color = border; c.drawRect((b.left + s).toFloat(), (b.top + s).toFloat(), b.right.toFloat(), b.bottom.toFloat(), p) }
        p.color = border; c.drawRect(b.left.toFloat(), b.top.toFloat(), (b.right - s).toFloat(), (b.bottom - s).toFloat(), p)
        p.color = ground; c.drawRect((b.left + l).toFloat(), (b.top + l).toFloat(), (b.right - s - l).toFloat(), (b.bottom - s - l).toFloat(), p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** An icon of the duotone pack, its solid and soft layers each in a theme colour. */
class DuoDrawable(c: Context, val icon: Duo, solid: Int, soft: Int) : Drawable() {
    private val a = c.getDrawable(icon.a)!!.mutate()
    private val b = c.getDrawable(icon.b)!!.mutate()
    init { tint(solid, soft) }
    fun tint(solid: Int, soft: Int) {
        a.colorFilter = PorterDuffColorFilter(solid, PorterDuff.Mode.SRC_IN)
        b.colorFilter = PorterDuffColorFilter(soft, PorterDuff.Mode.SRC_IN)
        invalidateSelf()
    }
    override fun onBoundsChange(r: android.graphics.Rect) { a.bounds = r; b.bounds = r }
    override fun draw(c: Canvas) { b.draw(c); a.draw(c) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(f: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** A key: a boxed word or icon that inverts while it has the focus or a finger on it. [filled] is the accent one. */
class Key(c: Context, val label: String, private val icon: Duo? = null, filled: Boolean = false, private val onTap: () -> Unit) : TextView(c) {
    var filled = filled; set(v) { if (field != v) { field = v; look() } }
    var on = false; set(v) { if (field != v) { field = v; look() } }
    private var glyph: DuoDrawable? = null

    init {
        typeface = Theme.monoBold; paint.isFakeBoldText = true; paint.textSize = u(10.5).toFloat(); includeFontPadding = false
        gravity = Gravity.CENTER; isFocusable = true; isClickable = true; text = label
        minHeight = u(24); minWidth = u(26); pad(7, 5)
        setOnClickListener { onTap() }
        icon?.let { setIcon(it, label) }
        look()
    }

    fun setIcon(d: Duo, description: String) {
        text = ""; contentDescription = description
        glyph = DuoDrawable(context, d, Theme.ink, Theme.dim); look()
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); if (isAttachedToWindow) look() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); look() }

    private fun look() {
        val hot = isFocused || isPressed
        val ground = when { hot || on -> Theme.ink; filled -> Theme.accent; else -> Theme.paper }
        val front = when { hot || on -> Theme.paper; filled -> Theme.onAccent; else -> Theme.ink }
        background = BoxDrawable(ground, if (filled && !hot && !on) Theme.accent else Theme.ink)
        setTextColor(front)
        glyph?.tint(front, if (filled && !hot) front else Theme.dim)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        glyph?.let {
            val s = minOf(minOf(width, height) - u(8), u(24)); val x = (width - s) / 2; val y = (height - s) / 2
            it.setBounds(x, y, x + s, y + s); it.draw(canvas)
        }
    }
}

/** The dotted hairline between sections. */
class DottedRule(c: Context) : View(c) {
    private val p = Paint().apply { color = Theme.ink }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), maxOf(1, u(.5)))
    override fun onDraw(canvas: Canvas) {
        var x = 0f; val d = height.toFloat()
        while (x < width) { canvas.drawRect(x, 0f, x + d, d, p); x += d * 3 }
    }
}

/** A list whose row under the focus is inked. Rows read [isActive] when they bind. */
class RetroList(c: Context) : ListView(c) {
    init {
        divider = null; selector = ColorDrawable(Color.TRANSPARENT); cacheColorHint = Color.TRANSPARENT
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; itemsCanFocus = false
        setPadding(0, 0, 0, u(6)); clipToPadding = false
    }
    // A new row hears that it is selected before it is in the list, so the rows look again once they are.
    private fun show() { for (i in 0 until childCount) (getChildAt(i) as? ListRow)?.refresh() }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(ch, l, t, r, b); show() }
    override fun onFocusChanged(on: Boolean, d: Int, r: android.graphics.Rect?) { super.onFocusChanged(on, d, r); show() }
}

/** A row that turns ink-on-paper into paper-on-ink while selected; [look] recolours what it holds. */
class ListRow(c: Context) : LinearLayout(c) {
    var look: (hot: Boolean) -> Unit = {}
        set(v) { field = v; was = null; refresh() }
    private var was: Boolean? = null
    init { gravity = Gravity.CENTER_VERTICAL; pad(12, 8); setWillNotDraw(false) }
    override fun drawableStateChanged() { super.drawableStateChanged(); refresh() }
    internal fun refresh() {
        // A list keeps its selection when the focus is elsewhere, so ask for both.
        val hot = isPressed || (isSelected && drawableState.any { it == android.R.attr.state_focused || it == android.R.attr.state_window_focused } && (parent as? View)?.isFocused == true)
        if (hot == was) return
        was = hot; setBackgroundColor(if (hot) Theme.hot else Color.TRANSPARENT); look(hot)
    }
}

/** A one-line text box. */
fun field(c: Context, hint: String, value: String = "", action: Int = EditorInfo.IME_ACTION_DONE, onDone: () -> Unit) = Typing(c).apply {
    typeface = Theme.sans; paint.textSize = u(15).toFloat(); includeFontPadding = false
    background = BoxDrawable(Theme.paper, Theme.ink); pad(8, 8)
    setTextColor(Theme.ink); setHintTextColor(Theme.dim); highlightColor = Theme.rule
    this.hint = hint; setText(value); setSelection(value.length)
    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    imeOptions = action or EditorInfo.IME_FLAG_NO_EXTRACT_UI; maxLines = 1
    setOnEditorActionListener { _, _, e -> if (e == null || e.action == KeyEvent.ACTION_DOWN) onDone(); true }
}

/** Opens a list at row [i], [top] pixels down, with the keypad on it. Said twice: a list that isn't laid out yet forgets. */
fun RetroList.startAt(i: Int, top: Int = 0) { setSelectionFromTop(i, top); keysStartHere(); post { setSelectionFromTop(i, top) } }

/** Where the keypad starts on a screen, also for the first key pressed after touching it. */
fun View.keysStartHere() { isFocusedByDefault = true; requestFocus() }

/** Every popup: a boxed card with a hard shadow and an inked title bar. */
class RetroDialog(private val a: Activity, title: String) : Dialog(a, android.R.style.Theme_Material_Light_Dialog_NoActionBar) {
    private val body = column(a)
    init {
        val card = column(a).apply { background = BoxDrawable(Theme.paper, Theme.ink, 1f, 4f); setPadding(u(1), u(1), u(5), u(5)) }
        card.add(mono(a, title.uppercase(), 11, Theme.paper, true).apply { setBackgroundColor(Theme.hot); pad(10, 7) }.oneLine())
        card.add(ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(body.apply { pad(10, 10) }) })
        setContentView(card)
        // Turned while the box is open: it takes the other width.
        card.add(object : View(a) { override fun onConfigurationChanged(c: android.content.res.Configuration) { super.onConfigurationChanged(c); fits() } }, h = 0)
        window!!.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); fits()
            attributes = attributes.apply { dimAmount = .35f }
            setSoftInputMode(softInput(a, false))
        }
    }
    private fun fits() = window!!.setLayout(u(if (a.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) 280 else 220), WRAP)
    fun text(s: String) = apply { body.add(sans(a, s, 14).apply { setLineSpacing(0f, 1.15f) }, b = 8) }
    fun view(v: View) = apply {
        body.add(v, b = 8)
        if (v is EditText) box = v
        if (v is Typing) {
            v.onLeave = { cancel() }
            if (v.tapping) body.add(mono(a, "*  DELETE    #  ABC / 123\nHOLD #  ON-SCREEN KEYBOARD", 8.5, Theme.dim, true).apply { setLineSpacing(0f, 1.25f) }, b = 9)
        }
    }   // typing starts in the box
    fun key(label: String, filled: Boolean = false, onTap: () -> Unit) = apply {
        val k = body.add(Key(a, label, filled = filled) { dismiss(); onTap() }, b = 5)
        if (first == null || (filled && first?.filled == false)) first = k
    }
    private var box: EditText? = null
    private var first: Key? = null
    private var deaf = 0L
    /** For a question that comes up by itself: a press meant for what was there before must not answer it. */
    fun calm() = apply { deaf = android.os.SystemClock.uptimeMillis() + 700 }
    override fun dispatchTouchEvent(e: android.view.MotionEvent) = if (android.os.SystemClock.uptimeMillis() < deaf) true else super.dispatchTouchEvent(e)
    /** Typing starts in the text box; without one, OK is ready on the main key. */
    override fun show() { (box ?: first)?.isFocusedByDefault = true; super.show(); (box ?: first)?.requestFocus() }
    fun withKeyboard() = apply { window!!.setSoftInputMode(softInput(a, true)) }

    override fun dispatchKeyEvent(sent: KeyEvent): Boolean {
        val e = Pad.turn(context, sent)
        Keypad.heard(context, e)
        if (e.downTime < deaf) return true
        val typing = currentFocus is EditText
        if (e.keyCode == KeyEvent.KEYCODE_SOFT_RIGHT || (!typing && e.keyCode == KeyEvent.KEYCODE_STAR)) { if (e.action == KeyEvent.ACTION_UP) cancel(); return true }
        return super.dispatchKeyEvent(if (typing) e else Pad.asArrows(context, e))
    }
}

/** The on-screen keyboard comes by itself only on a phone without keys. */
internal fun softInput(c: Context, wanted: Boolean) = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or when {
    Keypad.types(c) -> WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
    wanted -> WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
    else -> 0
}

/** "radio" + ".fm": the file-name title of every app. */
fun title(c: Context, name: String, ext: String) = mono(c, SpannableString(name + ext).apply {
    setSpan(ForegroundColorSpan(Theme.accent), name.length, name.length + ext.length, 0)
}, 13, bold = true).oneLine()

/** A line of small print that is a link: underlined, inked while it has the focus. */
class Credit(c: Context, s: String, onTap: () -> Unit) : TextView(c) {
    init {
        typeface = Theme.mono; paint.textSize = u(9.5).toFloat(); paint.letterSpacing = -.02f; paint.isUnderlineText = true; includeFontPadding = false
        text = s; pad(0, 4); isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; setOnClickListener { onTap() }; look()
    }
    private fun look() { val hot = isFocused || isPressed; setTextColor(if (hot) Theme.paper else Theme.dim); setBackgroundColor(if (hot) Theme.ink else Color.TRANSPARENT) }
    override fun drawableStateChanged() { super.drawableStateChanged(); if (isAttachedToWindow) look() }
}
