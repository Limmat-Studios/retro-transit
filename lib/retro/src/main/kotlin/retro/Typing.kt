package retro

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.provider.Settings
import android.text.InputType
import android.text.Spanned
import android.text.style.UnderlineSpan
import android.view.InputDevice
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/** Which keys the phone has, and who turns them into letters. */
object Keypad {
    /** Letter keys were pressed: the QWERTY keypad is on, so a digit is a digit. */
    var qwerty = false
    private var pressed = false

    /** Every key goes by here. An arrow or a digit that no on-screen keyboard sent means there are keys, whatever the phone says of itself. */
    fun heard(c: Context, e: KeyEvent) {
        if (e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return
        if (e.keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_DPAD_CENTER && !pressed) { pressed = true; memory(c).edit().putBoolean("pressed", true).apply() }
        if (e.keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z && InputDevice.getDevice(e.deviceId)?.isVirtual == false) qwerty = true
    }
    /** Readable before the phone's first unlock too: an alarm may ring then. */
    internal fun memory(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("keypad", Context.MODE_PRIVATE)

    private fun real(c: Context) = pressed || memory(c).getBoolean("pressed", false) || c.resources.configuration.keyboard == Configuration.KEYBOARD_12KEY ||
        InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let { !it.isVirtual && it.hasKeys(KeyEvent.KEYCODE_5)[0] } == true }

    /** A keyboard app made for keypads (T9, JakeType) reads the keys itself and shows only its words, so it is left alone. */
    private fun reads(c: Context): Boolean {
        val id = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.lowercase() ?: return false
        return listOf("t9", "jake", "keypad", "multitap").any { it in id }
    }

    /** The keys do the typing, so the on-screen keyboard waits until it is asked for. */
    fun types(c: Context) = real(c) && !reads(c)
}

/**
 * A text box for the phone's own keys: 2 to 9 write letters by pressing again, held down their digit; 0 is space, * deletes
 * (and leaves an empty box), # changes abc, ABC and 123, OK finishes. Touching the box or holding # opens the on-screen keyboard.
 */
class Typing(c: Context) : EditText(c) {
    private enum class Mode(val tag: String) { AUTO("Abc"), CAPS("ABC"), DIGITS("123") }
    private var keys = Keypad.types(c)
    private var mode = Mode.AUTO; set(v) { field = v; invalidate() }
    /** False where digits are looked up as they are. */
    var letters = true; set(v) { field = v; room() }
    /** What * does in an empty box. */
    var onLeave: () -> Unit = { @Suppress("DEPRECATION") (c as? Activity)?.onBackPressed() }

    private var key = -1; private var turn = 0; private var at = -1; private var upper = false   // the letter still being chosen
    private val line = UnderlineSpan()
    private val settle = Runnable { settle() }
    private var down = 0; private var held = false

    init {
        setOnClickListener { openKeyboard() }
        showSoftInputOnFocus = !keys
    }

    private val number get() = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER
    private val many get() = inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0 && !number
    /** The keys write letters here, and the box says in which way. */
    val tapping get() = keys && letters && !Keypad.qwerty && !number

    fun openKeyboard() { requestFocus(); context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }

    /** Keyboard apps for the screen take the digits of real keys too, so the box reads its keys before them. */
    override fun onKeyPreIme(code: Int, e: KeyEvent): Boolean {
        Keypad.heard(context, e)
        if (!keys && Keypad.types(context)) {   // the first press tells: from here on the keys type
            keys = true; showSoftInputOnFocus = false; room()
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
        }
        val mine = keys && e.flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0 && (code == KeyEvent.KEYCODE_DPAD_CENTER || (!Keypad.qwerty &&
            (code == KeyEvent.KEYCODE_STAR || code == KeyEvent.KEYCODE_POUND || code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9)))
        if (!mine) return super.onKeyPreIme(code, e)
        return if (e.action == KeyEvent.ACTION_DOWN) onKeyDown(code, e) else if (e.action == KeyEvent.ACTION_UP) onKeyUp(code, e) else true
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!keys || e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return super.onKeyDown(code, e)
        val first = e.repeatCount == 0
        if (first) { down = code; held = false }
        when {
            code == KeyEvent.KEYCODE_DPAD_CENTER -> return true
            Keypad.qwerty -> return super.onKeyDown(code, e)
            code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> digit(code - KeyEvent.KEYCODE_0, e.repeatCount)
            code == KeyEvent.KEYCODE_STAR -> if (text.isNotEmpty()) { settle(); held = true; super.onKeyDown(KeyEvent.KEYCODE_DEL, KeyEvent(e.action, KeyEvent.KEYCODE_DEL)) }
            code == KeyEvent.KEYCODE_POUND -> if (!first && !held) { held = true; openKeyboard() }
            else -> { settle(); return super.onKeyDown(code, e) }
        }
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        val mine = down == code; if (mine) down = 0
        if (!keys || e.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return super.onKeyUp(code, e)
        when {
            code == KeyEvent.KEYCODE_DPAD_CENTER -> if (mine) { settle(); if (many) insert("\n") else onEditorAction(imeOptions and android.view.inputmethod.EditorInfo.IME_MASK_ACTION) }
            Keypad.qwerty -> return super.onKeyUp(code, e)
            code == KeyEvent.KEYCODE_STAR -> if (mine && !held) onLeave()
            code == KeyEvent.KEYCODE_POUND -> if (mine && !held && tapping) { settle(); mode = Mode.entries[(mode.ordinal + 1) % 3] }
            code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {}
            else -> return super.onKeyUp(code, e)
        }
        return true
    }

    private fun digit(n: Int, repeat: Int) {
        if (number || !letters || mode == Mode.DIGITS) { if (repeat == 0) insert("$n"); return }
        if (repeat > 1) return
        if (repeat == 1) { if (key == n && choosing()) put("$n"); settle(); return }   // held down: the digit itself
        val set = LETTERS[n]
        if (key == n && choosing()) turn = (turn + 1) % set.length
        else {
            settle(); upper = mode == Mode.CAPS || starts()
            insert(" "); key = n; turn = 0; at = selectionEnd - 1
        }
        put(set[turn].toString().let { if (upper) it.uppercase() else it })
        removeCallbacks(settle); postDelayed(settle, 1000)
    }

    private fun choosing() = key >= 0 && at >= 0 && at < text.length && selectionStart == at + 1 && selectionEnd == at + 1
    private fun put(s: String) {
        text.replace(at, at + 1, s); setSelection(at + 1)
        text.setSpan(line, at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    private fun settle() { removeCallbacks(settle); key = -1; at = -1; text.removeSpan(line) }
    private fun insert(s: String) {
        val a = minOf(selectionStart, selectionEnd).coerceAtLeast(0); val b = maxOf(selectionStart, selectionEnd).coerceAtLeast(0)
        text.replace(a, b, s); setSelection(minOf(a + s.length, text.length))
    }

    /** The first letter of a sentence is a capital one, where the box is for sentences. */
    private fun starts(): Boolean {
        if (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES == 0) return false
        val before = text.substring(0, minOf(selectionStart, selectionEnd).coerceAtLeast(0))
        val words = before.trimEnd(' ')
        return words.isEmpty() || words.last() == '\n' || (words.length < before.length && words.last() in ".!?")
    }

    // ---- "Abc" in the corner ----

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var side = -1
    private fun room() { if (side >= 0) super.setPadding(paddingLeft, paddingTop, side + if (tapping) u(24) else 0, paddingBottom); invalidate() }
    override fun setPadding(l: Int, t: Int, r: Int, b: Int) { side = r; super.setPadding(l, t, r, b); room() }
    override fun onFocusChanged(on: Boolean, d: Int, r: android.graphics.Rect?) { super.onFocusChanged(on, d, r); room() }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (!tapping || !isFocused) return
        p.typeface = Theme.monoBold; p.textSize = u(9.5).toFloat(); p.color = Theme.dim; p.textAlign = Paint.Align.RIGHT
        val y = if (many) height - u(8).toFloat() else height / 2f - (p.ascent() + p.descent()) / 2
        c.drawText(mode.tag, (scrollX + width - u(8)).toFloat(), scrollY + y, p)
    }

    private companion object {
        val LETTERS = listOf(" 0", ".,?!'-:/@_&1", "abc2àáç", "def3èéë", "ghi4íï", "jkl5·", "mno6òóñö", "pqrs7ß", "tuv8úü", "wxyz9")
    }
}
