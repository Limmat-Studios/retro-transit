package retro

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** A frame of LED dots: off, ink, accent (HOT), or half-lit. */
class DotGrid(val cols: Int, val rows: Int) {
    val cells = ByteArray(cols * rows)

    operator fun get(c: Int, r: Int): Byte = if (c in 0 until cols && r in 0 until rows) cells[r * cols + c] else OFF
    operator fun set(c: Int, r: Int, v: Byte) { if (c in 0 until cols && r in 0 until rows) cells[r * cols + c] = v }
    fun clear() = cells.fill(OFF)
    fun fill(c: Int, r: Int, w: Int, h: Int, v: Byte) { for (y in r until r + h) for (x in c until c + w) this[x, y] = v }

    /** Writes in the 5x7 font; [scale] makes each dot a block. */
    fun text(s: String, c: Int, r: Int, v: Byte = INK, scale: Int = 1) {
        var x = c
        for (ch in s) {
            for (y in 0 until 7) {
                val bits = glyph(ch, y)
                for (b in 0 until 5) if (bits shr (4 - b) and 1 == 1) fill(x + b * scale, r + y * scale, scale, scale, v)
            }
            x += 6 * scale
        }
    }

    fun centered(s: String, r: Int, v: Byte = INK, scale: Int = 1) = text(s, (cols - width(s) * scale) / 2, r, v, scale)

    companion object {
        const val OFF: Byte = 0
        const val INK: Byte = 1
        const val HOT: Byte = 2
        const val HALF: Byte = 3
        fun width(s: String) = maxOf(0, s.length * 6 - 1)

        private fun glyph(ch: Char, row: Int): Int {
            var i = Glyphs.chars.indexOf(ch)
            if (i < 0) i = Glyphs.chars.indexOf(ch.uppercaseChar())
            return if (i < 0) 0 else Glyphs.rows[i * 7 + row].code - 64
        }
    }
}

/** Shows a [DotGrid] at a whole number of pixels per dot, as wide as fits. */
open class DotView(context: Context, cols: Int, rows: Int) : View(context) {
    var grid = DotGrid(cols, rows); private set
    protected var pitch = 1; private set
    protected var left0 = 0; private set
    protected var top0 = 0; private set
    private var backdrop: Bitmap? = null
    /** Without the unlit dots, for small pictures among text. */
    var bare = false
    /** Bare, but the dots keep apart: letters on plain paper. */
    var apart = false
    private val paint = Paint()
    private var points = FloatArray(cols * rows * 2)
    private var drawn: ByteArray? = null

    /** Draws the grid again if a dot has changed since the last time: a moving display is still for most of its ticks. */
    fun show() { if (drawn?.contentEquals(grid.cells) != true) invalidate() }

    /** Another number of dots, for displays that fill what room there is. */
    fun regrid(cols: Int, rows: Int) {
        if (cols == grid.cols && rows == grid.rows) return
        grid = DotGrid(cols, rows); points = FloatArray(cols * rows * 2); measureDots()
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w); val room = MeasureSpec.getSize(h)
        val tall = (width / grid.cols) * grid.rows
        setMeasuredDimension(width, when (MeasureSpec.getMode(h)) {
            MeasureSpec.EXACTLY -> room
            MeasureSpec.AT_MOST -> if (tall <= room) tall else maxOf(1, room / grid.rows) * grid.rows   // smaller dots where the page is low
            else -> tall
        })
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = measureDots()

    private fun measureDots() {
        if (width == 0 || height == 0) return
        pitch = maxOf(1, minOf(width / grid.cols, height / grid.rows))
        left0 = (width - pitch * grid.cols) / 2
        top0 = (height - pitch * grid.rows) / 2
        backdrop = null; drawn = null
        invalidate()
    }


    protected open fun colorOf(v: Byte) = when (v) {
        DotGrid.INK -> Theme.ink
        DotGrid.HOT -> Theme.accent
        DotGrid.HALF -> Theme.dim
        else -> Theme.unlit
    }

    override fun onDraw(canvas: Canvas) {
        val gap = if (bare && !apart) 0 else if (pitch >= 10) 2 else if (pitch >= 3) 1 else 0
        val back = backdrop ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it); c.drawColor(Color.TRANSPARENT)
            paint.color = Theme.unlit
            if (!bare) for (r in 0 until grid.rows) for (x in 0 until grid.cols) dot(c, x, r, gap)
            backdrop = it
        }
        canvas.drawBitmap(back, 0f, 0f, null)
        drawn.let { if (it != null && it.size == grid.cells.size) grid.cells.copyInto(it) else drawn = grid.cells.copyOf() }
        paint.strokeWidth = (pitch - gap).toFloat()
        paint.strokeCap = Paint.Cap.SQUARE
        val half = (pitch - gap) / 2f
        for (v in 1..3) {
            var n = 0
            for (i in grid.cells.indices) if (grid.cells[i].toInt() == v) {
                points[n++] = left0 + (i % grid.cols) * pitch + half
                points[n++] = top0 + (i / grid.cols) * pitch + half
            }
            if (n > 0) { paint.color = colorOf(v.toByte()); canvas.drawPoints(points, 0, n, paint) }
        }
    }

    private fun dot(c: Canvas, x: Int, y: Int, gap: Int) {
        val l = left0 + x * pitch; val t = top0 + y * pitch
        c.drawRect(l.toFloat(), t.toFloat(), (l + pitch - gap).toFloat(), (t + pitch - gap).toFloat(), paint)
    }
}

/** Until the next beat, fifteen a second: whatever moves on a page moves on the same one, so the display is drawn once for all of it. */
fun nextBeat() = 66 - android.os.SystemClock.uptimeMillis() % 66

/** One line of small dots that runs past when the text is longer than the strip. */
class Ticker(context: Context) : DotView(context, 108, 9) {
    private var offset = 0
    var text = ""
        set(value) {
            if (field == value) return
            field = value; offset = 0; contentDescription = value; paint()
        }
    private val step = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || !hasWindowFocus() || DotGrid.width(text) <= grid.cols - 1) return
            offset++; paint()
        }
    }

    private fun paint() {
        grid.clear()
        val w = DotGrid.width(text)
        if (w <= grid.cols - 1) grid.text(text, 1, 1)
        else {
            val loop = w + 30
            if (offset >= loop) offset = 0
            grid.text(text, 1 - offset, 1); grid.text(text, 1 - offset + loop, 1)
        }
        invalidate()
        removeCallbacks(step)
        if (w > grid.cols - 1) postDelayed(step, if (offset == 0) 1500 else nextBeat())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); if (hasFocus) paint() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); paint() }
}
