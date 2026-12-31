package retro

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri

/** The palettes (paper, ink, dim, unlit, rule, accent), each colour as light to dark. The order is stored: add new ones at the end. */
enum class Palette(vararg val c: Pair<Int, Int>) {
    /** White, dark charcoal and an orange accent: the look everything is designed in. */
    CHARCOAL(0xFFFFFF to 0x1C1D20, 0x26272B to 0xFFFFFF, 0x85878D to 0x8F9198, 0xEBEBED to 0x2C2D32, 0xC9CACE to 0x45474E, 0xFF6B1A to 0xFF7A2E),
    PAPER(0xF1EFEA to 0x0F0F0E, 0x141414 to 0xF1EFEA, 0x8C8A85 to 0x7C7A76, 0xDAD7D0 to 0x262624, 0xBDBAB3 to 0x3A3936, 0xE0381F to 0xF04A2E),
    AMBER(0xF4EAD5 to 0x110B04, 0x2B1A07 to 0xFFB547, 0x8F7A5C to 0x9A6A2C, 0xE4D5B5 to 0x2A1C0B, 0xC9B592 to 0x4A3416, 0xD9480F to 0xFF4E1F),
    GREEN(0xD3DBB0 to 0x0A1107, 0x1C2810 to 0x9BE37A, 0x667348 to 0x5C8048, 0xBEC898 to 0x16230F, 0xA2AD7C to 0x2C4020, 0xB8340F to 0xFF6B3D),
    BLUE(0xE6EEF5 to 0x06101C, 0x0E1A2B to 0x86D6FF, 0x7A8899 to 0x4E7290, 0xCFDBE7 to 0x0F2236, 0xA9B8C8 to 0x1D3A56, 0xD62F6B to 0xFF5A86),
    VANILLA(0xEDE0C8 to 0x241A11, 0x4B3621 to 0xEDE0C8, 0x8C7A63 to 0x9A8A72, 0xDCCDB0 to 0x3A2B1E, 0xC4B293 to 0x54412E, 0xC8322B to 0xE0463C),
    EMBER(0xF2E6D3 to 0x1C0E06, 0x6E2708 to 0xD2B48C, 0x9C7A5A to 0x8F6E4E, 0xE3CFAE to 0x37200F, 0xD2B48C to 0x5A3420, 0xE25822 to 0xE25822),
    SAGE(0xE3D9C6 to 0x1A2016, 0x2F3A28 to 0xC9D5B8, 0x7A8570 to 0x7E8C6E, 0xD1CAB3 to 0x2A3323, 0x9CAF88 to 0x435039, 0xC8643C to 0xD9744A),
    FOREST(0xF4E7D6 to 0x10241A, 0x2E5E3E to 0xDCCBAA, 0x8A8470 to 0x7F9483, 0xE7D5BD to 0x1C3A29, 0xDCCBAA to 0x2E5E3E, 0xD9784F to 0xF5C0A0);

    fun color(i: Int, dark: Boolean): Int {
        val p = c[i]
        return 0xFF000000.toInt() or (if (dark) p.second else p.first)
    }
}

enum class Mode { AUTO, LIGHT, DARK }

/** The colours every screen draws with. The home app owns the choice; the other apps ask it each time they open. */
object Theme {
    /** Held sideways, the arrows and 2 4 6 8 turn with the phone. */
    var keysTurn = true; private set
    /** The app the lock screen has opened and lets in front of it without the code. */
    var guest = ""; private set
    const val AUTHORITY = "com.limmatstudios.sidephone.home.theme"
    var palette = Palette.CHARCOAL; private set
    var mode = Mode.AUTO; private set
    var dark = false; private set

    /** A plain colour that the page in front lies on instead of the paper; the other colours then follow from it. */
    var ground: Int? = null
        set(v) { field = v; if (v != null) { onGround = if (contrast(v, CHARCOAL) >= contrast(v, WHITE)) CHARCOAL else WHITE } }
    private var onGround = CHARCOAL
    private const val CHARCOAL = 0xFF26272B.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private fun contrast(a: Int, b: Int): Float { val x = Color.luminance(a); val y = Color.luminance(b); return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f) }
    private fun mix(part: Float): Int {
        val g = ground!!; var out = 0xFF000000.toInt()
        for (s in intArrayOf(16, 8, 0)) out = out or ((((g shr s) and 255) * (1 - part) + ((onGround shr s) and 255) * part).toInt() shl s)
        return out
    }

    val paper get() = ground ?: palette.color(0, dark)
    val ink get() = if (ground != null) onGround else palette.color(1, dark)
    val dim get() = if (ground != null) mix(if (onGround == WHITE) .6f else .68f) else palette.color(2, dark)
    val unlit get() = if (ground != null) mix(.1f) else palette.color(3, dark)
    val rule get() = if (ground != null) mix(.25f) else palette.color(4, dark)
    val accent: Int get() { val a = palette.color(5, dark); val g = ground ?: return a; return if (contrast(a, g) >= 1.9f) a else WHITE }
    /** What the marked row of a list lies on. */
    val hot get() = ink
    /** Quiet words on [hot]. */
    val dimHot get() = dim

    /** Light signs of the phone on a dark page. */
    val night get() = ground?.let { onGround == WHITE } ?: dark
    /** Text on the accent: always the dark one of the pair. */
    val onAccent get() = palette.color(0, true)

    lateinit var dots: Typeface; private set
    val mono: Typeface = Typeface.MONOSPACE
    val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val sansMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    /** One unit is 1/240 of the screen's width (2 px on the Sidephone), whatever density the system reports. */
    var unit = 2f; private set

    /** Reads the choice; true when it differs from what is on screen. */
    fun load(context: Context): Boolean {
        if (!::dots.isInitialized) dots = Typeface.createFromAsset(context.assets, "retro-dot.ttf")
        val m = context.resources.displayMetrics
        unit = maxOf(1f, minOf(m.widthPixels, m.heightPixels) / 240f)
        val before = Triple(palette, mode, dark)
        try {
            context.contentResolver.query(Uri.parse("content://$AUTHORITY"), null, null, null, null)?.use {
                if (it.moveToFirst()) {
                    palette = Palette.entries.getOrElse(it.getInt(0)) { Palette.CHARCOAL }
                    mode = Mode.entries.getOrElse(it.getInt(1)) { Mode.AUTO }
                    keysTurn = it.columnCount < 3 || it.getInt(2) == 1
                    guest = if (it.columnCount < 4) "" else it.getString(3) ?: ""
                }
            }
        } catch (_: Exception) { }   // no home app: keep CHARCOAL, light or dark with the phone
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        dark = when (mode) { Mode.AUTO -> night; Mode.LIGHT -> false; Mode.DARK -> true }
        return before != Triple(palette, mode, dark)
    }
}

fun u(v: Number): Int = Math.round(v.toFloat() * Theme.unit)
