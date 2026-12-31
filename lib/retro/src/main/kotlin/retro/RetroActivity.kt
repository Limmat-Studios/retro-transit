package retro

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.EditText
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView

enum class Dir(val dx: Int, val dy: Int) { UP(0, -1), DOWN(0, 1), LEFT(-1, 0), RIGHT(1, 0) }

/** What the keypads' keys mean: arrows, 2 4 6 8 on the numeric one, W A S D on the QWERTY one. */
object Pad {
    fun dir(code: Int): Dir? = when (code) {
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_W -> Dir.UP
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_S -> Dir.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_A -> Dir.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_D -> Dir.RIGHT
        else -> null
    }

    fun ok(code: Int) = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
        code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_5 || code == KeyEvent.KEYCODE_SPACE

    // ---- Held sideways: the keypad has turned with the phone, so the key that points up is another one. ----

    private val ring = listOf(Dir.UP, Dir.RIGHT, Dir.DOWN, Dir.LEFT)   // the keys clockwise, as they lie on the keypad
    private fun quarters(c: Context): Int {
        val d = c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return 0
        return when (d.rotation) { Surface.ROTATION_90 -> 1; Surface.ROTATION_180 -> 2; Surface.ROTATION_270 -> 3; else -> 0 }
    }
    private fun Dir.turned(q: Int) = ring[(ring.indexOf(this) + 4 - q) % 4]
    private fun arrow(d: Dir) = when (d) { Dir.UP -> KeyEvent.KEYCODE_DPAD_UP; Dir.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN; Dir.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT; Dir.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT }
    private fun isArrow(code: Int) = code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT

    /** Which arrow a key of the hardware is while the phone stands upright. Linux numbers them alike everywhere; what is seen upright counts more. */
    private val upright = HashMap<Int, Int>().apply { put(103, KeyEvent.KEYCODE_DPAD_UP); put(108, KeyEvent.KEYCODE_DPAD_DOWN); put(105, KeyEvent.KEYCODE_DPAD_LEFT); put(106, KeyEvent.KEYCODE_DPAD_RIGHT) }
    private var read = false

    /**
     * An arrow as the hand means it. Some phones turn the arrows themselves with the display, others leave it to nobody: the hardware's
     * own number tells them apart, so an arrow is turned here only when the phone hasn't done it.
     */
    fun turn(c: Context, e: KeyEvent): KeyEvent {
        if (!isArrow(e.keyCode) || e.scanCode == 0) return e
        val memory = Keypad.memory(c)
        if (!read) { read = true; memory.all.forEach { (k, v) -> k.removePrefix("scan").takeIf { it != k }?.toIntOrNull()?.let { upright[it] = v as Int } } }
        val q = quarters(c)
        if (q == 0) { if (upright[e.scanCode] != e.keyCode) { upright[e.scanCode] = e.keyCode; memory.edit().putInt("scan${e.scanCode}", e.keyCode).apply() }; return e }
        if (!Theme.keysTurn || upright[e.scanCode] != e.keyCode) return e
        return e.with(arrow(dir(e.keyCode)!!.turned(q)))
    }

    /** The direction of a key in a game: the arrows as [turn] left them, the digits and letters with the phone. */
    fun dir(c: Context, code: Int): Dir? = dir(code)?.let { if (isArrow(code) || !Theme.keysTurn) it else it.turned(quarters(c)) }

    private fun KeyEvent.with(code: Int) = KeyEvent(downTime, eventTime, action, code, repeatCount, metaState, deviceId, scanCode, flags, source)

    /** 2 4 6 8 and 5 as arrows and OK, for screens that are not reading digits. */
    fun asArrows(c: Context, e: KeyEvent): KeyEvent = when (e.keyCode) {
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_6 -> e.with(arrow(dir(c, e.keyCode)!!))
        KeyEvent.KEYCODE_5 -> e.with(KeyEvent.KEYCODE_DPAD_CENTER)
        else -> e
    }
}

/** A full-paper screen. [build] makes the views; they are made again when the theme changes. */
abstract class RetroActivity : Activity() {
    protected open val digitsAreArrows get() = true
    protected open val fullScreen get() = false
    /** * goes back, # opens the menu and 0 presses the orange key, on every screen that isn't dialling. */
    protected open val keypadMenu get() = true
    /** Which of its pages an activity shows: drawn again on the same one, the focus stays where it was. */
    protected open val pageNow: Any? get() = null
    private var pageDrawn: Any? = null
    /** False while digits are being typed into something that isn't a text box. */
    protected open val zeroIsMain get() = true
    private val barKeys = ArrayList<Key>()

    abstract fun build(root: LinearLayout)

    override fun onCreate(state: Bundle?) {
        Theme.load(this)
        super.onCreate(state)
        if (Keypad.types(this)) {
            // Asked for, the on-screen keyboard slides the page up rather than squeezing it, unless the page says it can shrink.
            val fit = window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
            window.setSoftInputMode((if (fit == 0) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN else fit) or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        letIn()
        try { contentResolver.registerContentObserver(android.net.Uri.parse("content://${Theme.AUTHORITY}"), false, door) } catch (_: SecurityException) { }   // no home app
        rebuild()
    }

    /** Opened from the lock screen, where the user has put this app, it stays in front of the lock; anywhere else nothing changes. Home says which it is, so nobody else can. */
    protected var overLock = false; private set
    /** What a page keeps to itself, such as a lit lamp. */
    protected open val staysOverLock get() = false
    private val door = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) { override fun onChange(self: Boolean) { Theme.load(this@RetroActivity); letIn() } }
    private fun letIn() { val may = Theme.guest == packageName; if (may == overLock) return; overLock = may; setShowWhenLocked(may || staysOverLock) }
    override fun onDestroy() { contentResolver.unregisterContentObserver(door); super.onDestroy() }

    /** The look this screen was drawn in. Another screen of the same app may be the one that changed it. */
    private var look: Any? = null
    private fun follow() { Theme.load(this); letIn(); if (look != listOf(Theme.palette, Theme.dark, ground)) rebuild() }

    /** The phone lies on its side: wide and low, with room for two things side by side. */
    var wide = false; private set
    private fun lies() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** Two parts of a page: one under the other as ever, side by side when [wide]. [share] is the first one's width against the second's. */
    fun halves(root: LinearLayout, share: Float = 1f, first: (LinearLayout) -> Unit, second: (LinearLayout) -> Unit) {
        if (!wide) { first(root); second(root); return }
        val both = root.add(row(this).apply { gravity = Gravity.TOP; isBaselineAligned = false }, h = 0, weight = 1f)
        val a = column(this); val b = column(this)
        both.add(a, w = 0, h = MATCH, weight = share); both.add(b, w = 0, h = MATCH, weight = 1f, l = -8)
        first(a); second(b)
    }

    /** The same page the other way round. What was typed, chosen and scrolled to stays; where the focus was, it is again. */
    protected open fun turned() {
        val old = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)?.let(::all) ?: return rebuild()
        fun name(v: View) = v.javaClass to (v.contentDescription ?: (v as? Key)?.label)?.toString().takeIf { v is Key }
        val focus = old.find { it.isFocused }; val nth = focus?.let { f -> old.filter { name(it) == name(f) }.indexOf(f) } ?: 0
        val typed = old.filterIsInstance<EditText>().map { it.text.toString() to it.selectionEnd }
        val lists = old.filterIsInstance<AbsListView>().map { it.selectedItemPosition.takeIf { p -> p >= 0 } ?: it.firstVisiblePosition }
        val scrolls = old.filterIsInstance<ScrollView>().map { s -> s.scrollY.toFloat() / maxOf(1, (s.getChildAt(0)?.height ?: 1) - s.height) }
        rebuild()
        val top = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return
        val new = all(top)
        new.filterIsInstance<EditText>().let { l -> if (l.size == typed.size) l.zip(typed) { f, (s, at) -> if (f.text.toString() != s) f.setText(s); f.setSelection(at.coerceIn(0, f.text.length)) } }
        // Once it is laid out, and after the page itself has put the focus where a new page has it.
        top.post {
            if (!top.isAttachedToWindow) return@post
            new.filterIsInstance<AbsListView>().let { l -> if (l.size == lists.size) l.zip(lists) { v, i -> if (i < v.count) v.setSelection(i) } }
            new.filterIsInstance<ScrollView>().let { l -> if (l.size == scrolls.size) l.zip(scrolls) { s, part -> s.scrollTo(0, (part * maxOf(0, (s.getChildAt(0)?.height ?: 0) - s.height)).toInt()) } }
            if (focus != null) new.filter { name(it) == name(focus) }.getOrNull(nth)?.requestFocus()
        }
    }
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.takeIf { it !is AbsListView }?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } } ?: emptyList())

    /** A plain colour of its own to lie on, for pages that have one. */
    protected open val ground: Int? get() = null
    private var shown = false
    override fun onPause() { super.onPause(); shown = false }

    fun rebuild() {
        // Drawn again behind another page, it must not leave its colour to that one.
        val others = Theme.ground; Theme.ground = ground
        try { draw() } finally { if (!shown) Theme.ground = others }
    }

    private fun draw() {
        look = listOf(Theme.palette, Theme.dark, ground); wide = lies()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Theme.paper))
        window.statusBarColor = Theme.paper; window.navigationBarColor = Theme.paper
        if (fullScreen) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (Theme.night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val before = if (pageDrawn == pageNow && hasWindowFocus()) window.decorView.findFocus()?.let(::path) else null
        pageDrawn = pageNow
        barKeys.clear()
        val root = column(this)
        build(root)
        val chosen = root.findFocus()
        setContentView(root)
        // Drawn again under the user's hands (a new colour, a switch) the focus stays where it was; a new page
        // starts on its own first control. Once it is laid out: until then the system may pick another.
        val same = before?.fold(root as View?) { v, (i, type) -> (v as? ViewGroup)?.getChildAt(i)?.takeIf { it.javaClass == type } }
        val start = Runnable { if (root.isAttachedToWindow && same?.requestFocus() != true && chosen?.requestFocus() != true) root.restoreDefaultFocus() }
        start.run(); root.post(start)
    }

    /** Where a view sits, as steps down from the root. */
    private fun path(v: View): List<Pair<Int, Class<out View>>>? {
        val top = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return null
        val out = ArrayList<Pair<Int, Class<out View>>>(); var at = v
        while (at !== top) { val p = at.parent as? ViewGroup ?: return null; out.add(0, p.indexOfChild(at) to at.javaClass); at = p }
        return out
    }

    /** Everything a screen can do, for the keypad: what a long press on the selected row offers, then the top bar's keys. */
    protected open fun showMenu() {
        val todo = ArrayList<Pair<String, () -> Unit>>()
        val f = currentFocus
        // The row marked now: once the menu is open, a touch may have taken the mark away, or news the row itself.
        if (f is ListView || f is GridView) { f as AbsListView; val v = f.selectedView; val at = f.selectedItemPosition; val id = f.selectedItemId; val what = f.onItemLongClickListener
            if (v != null && at >= 0 && what != null) todo += "SELECTED ITEM…" to { if (f.isAttachedToWindow && at < (f.adapter?.count ?: 0)) what.onItemLongClick(f, v, at, id); Unit } }
        barKeys.filter { it.label != "Back" }.forEach { k -> todo += (k.contentDescription?.toString() ?: k.label).uppercase() to { k.performClick(); Unit } }
        (f as? Typing)?.let { if (it.tapping) todo += "ON-SCREEN KEYBOARD" to { it.openKeyboard() } }
        todo += moreActions()
        if (todo.size == 1) return todo[0].second()
        if (todo.isEmpty()) return
        RetroDialog(this, "Menu").apply { todo.forEach { (name, run) -> key(name) { run() } } }.show()
    }
    /** A menu with a single row is skipped and its row done at once, unless a screen says so. */
    protected open val alwaysMenu get() = false
    /** What a screen offers besides its top bar. */
    protected open fun moreActions(): List<Pair<String, () -> Unit>> = emptyList()
    /** The orange key's work, for 0. */
    protected open fun mainAction() { barKeys.firstOrNull { it.filled }?.performClick() }

    /** The keys every screen shares; true when [e] was one of them. */
    private fun sharedKey(e: KeyEvent): Boolean {
        val typing = currentFocus is EditText
        val run: () -> Unit = when (e.keyCode) {
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SOFT_LEFT -> ::showMenu
            KeyEvent.KEYCODE_SOFT_RIGHT -> { -> @Suppress("DEPRECATION") onBackPressed() }
            KeyEvent.KEYCODE_STAR -> if (typing) return false else { -> @Suppress("DEPRECATION") onBackPressed() }
            KeyEvent.KEYCODE_POUND -> if (typing) return false else ::showMenu
            KeyEvent.KEYCODE_0 -> if (typing || !zeroIsMain) return false else ::mainAction
            else -> return false
        }
        // On the way up, so that the same press can't also reach what it opens.
        if (e.action == KeyEvent.ACTION_DOWN) { if (e.repeatCount == 0) sharedDown = e.keyCode }
        else if (sharedDown == e.keyCode) { sharedDown = 0; if (!e.isCanceled) run() }
        return true
    }
    private var sharedDown = 0


    override fun onResume() { super.onResume(); shown = true; Theme.ground = ground; follow() }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); if (wide != lies()) { Theme.load(this); turned() } else follow() }

    override fun dispatchKeyEvent(sent: KeyEvent): Boolean {
        val e = Pad.turn(this, sent)
        Keypad.heard(this, e)
        return if (keypadMenu && sharedKey(e)) true else super.dispatchKeyEvent(if (digitsAreArrows && currentFocus !is EditText) Pad.asArrows(this, e) else e)
    }

    /** The top bar: the file-name title, then keys. */
    fun header(root: LinearLayout, name: String, ext: String, vararg keys: View): LinearLayout {
        val bar = row(this).apply { pad(12, 6) }
        bar.add(title(this, name, ext), w = 0, weight = 1f)
        if (fullScreen) bar.setPadding(u(14), u(12), u(14), u(6))   // clear of the screen's round corners
        keys.forEach { if (it is Key) barKeys.add(it) }
        keys.forEach { bar.add(it, w = WRAP, h = 24, l = 5) }
        root.add(bar)
        return bar
    }

    /** Opens a web page, or shows its address on a phone without a browser. */
    fun browse(url: String) {
        try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        catch (_: android.content.ActivityNotFoundException) { RetroDialog(this, "No browser").text(url).key("OK") {}.show() }
    }

    /** Whose data a page shows, as a quiet line that opens their site. */
    fun credit(s: String, url: String): View = Credit(this, s) { browse(url) }
}
