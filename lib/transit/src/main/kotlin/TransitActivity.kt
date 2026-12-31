package retro.transit

import android.Manifest
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import retro.*

/**
 * One town's metro, trains, trams and buses, from the station nearest to you to your favourites. The keys are those of
 * Swiss Trains: 1 to 9 open a favourite, a tap on either end of the departures changes it, Left and Right go through them.
 */
abstract class TransitActivity(private val city: City) : RetroActivity() {
    private val timetable by lazy { Timetable(city, "Retro${city.name.replace(" ", "")}/${packageManager.getPackageInfo(packageName, 0).versionName} (+https://retro-sidephone.web.app)") }
    private enum class Page { PLACES, FIND, TRIPS, LEGS }
    private val prefs by lazy { getSharedPreferences("transit", 0) }
    private var page = Page.PLACES
    private var places = emptyList<Station>()
    private var fixed: Station? = null                             // a station chosen to leave from, instead of the nearest
    private var near = emptyList<Station>(); private var nearAt = 0L
    private var where = ""                                         // what is wrong with finding it
    private var looking = false
    private var from: Station? = null; private var to: Station? = null
    private var swapped = false
    private var time = ""
    private var trips = emptyList<Trip>(); private var pages = 0; private var next = ""
    private var state = ""; private var trouble = false; private var asked = 0
    private var trip: Trip? = null
    private var found = emptyList<Station>(); private var forStart = false
    private var selected = 0; private var chosen = 0
    private var then: ((Station) -> Unit)? = null                  // looking for a station from the departures: what to do with it
    private var list: RetroList? = null
    private var board: DotView? = null; private var say: TextView? = null
    override val digitsAreArrows get() = page != Page.PLACES
    override val pageNow: Any? get() = listOf(page, to, swapped)

    override fun build(root: LinearLayout) {
        if (places.isEmpty() && page == Page.PLACES) { places = load("places"); fixed = load("from").firstOrNull(); if (near.isEmpty() && System.currentTimeMillis() - prefs.getLong("nearAt", 0) < 6 * 3_600_000L) near = load("near") }
        list = null; board = null; say = null
        when (page) { Page.PLACES -> places(root); Page.FIND -> find(root); Page.TRIPS -> trips(root); Page.LEGS -> legs(root) }
    }
    private fun go(p: Page) { page = p; rebuild() }

    private fun load(k: String): List<Station> = try { JSONArray(prefs.getString(k, "[]")).let { a -> List(a.length()) { a.getJSONObject(it).let { o -> Station(o.getString("name"), o.getString("code"), o.getDouble("lat"), o.getDouble("lon"), o.optString("kind")) } } } } catch (_: Exception) { emptyList() }
    private fun save() {
        prefs.edit().putString("places", pack(places)).putString("from", pack(listOfNotNull(fixed))).apply()
    }
    private fun pack(l: List<Station>) = JSONArray().apply { l.forEach { put(JSONObject().put("name", it.name).put("code", it.code).put("lat", it.lat).put("lon", it.lon).put("kind", it.kind)) } }.toString()

    // ---- Where from ----

    private val start get() = fixed ?: near.firstOrNull()

    private var insist = false                                     // the user asked: then even right after it failed
    private var giveUp: (() -> Unit)? = null
    private fun locate(then: () -> Unit = {}) {
        if (fixed != null) return then()
        if (near.isNotEmpty() && System.currentTimeMillis() - nearAt < 2 * 60_000) return then()
        if (!timetable.mayLocate(this)) { where = "Press OK to say where you are"; rows.notifyDataSetChanged(); return then() }
        waiters += then; if (looking) return                       // everyone who asks meanwhile gets the one answer
        looking = true; where = "Finding you…"; rows.notifyDataSetChanged()
        fun end() { looking = false; val w = waiters.toList(); waiters.clear(); if (isDestroyed) return; rows.notifyDataSetChanged(); w.forEach { it() } }
        var told = false; val force = insist; insist = false
        val stop = timetable.locate(this, force) { l ->
            told = true; giveUp = null
            if (l == null) { where = "Can't find you. OK to choose"; end() }
            else timetable.near(l) { s ->
                if (s == null) where = "No connection" else if (s.isEmpty()) where = "Not in ${city.name}. OK to choose" else { near = s; nearAt = System.currentTimeMillis(); where = ""; prefs.edit().putString("near", pack(s.take(3))).putLong("nearAt", nearAt).apply() }
                end()
            }
        }
        if (!told) giveUp = stop
    }
    private val waiters = ArrayList<() -> Unit>()

    private fun askWhere() {
        val d = RetroDialog(this, "Leave from")
        d.key(if (fixed == null && near.isNotEmpty()) "FIND ME AGAIN" else "THE NEAREST STATION", filled = true) {
            fixed = null; save(); near = emptyList(); insist = true
            if (!timetable.mayLocate(this)) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1) else locate()
            rows.notifyDataSetChanged()
        }
        (near.take(3) + places).distinctBy { it.id }.filter { it.id != start?.id }.forEach { s -> d.key(s.name.uppercase()) { fixed = s; save(); rebuild() } }
        d.key("ANOTHER STATION…") { look(true) }.show()
    }
    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (timetable.mayLocate(this)) locate()
        else RetroDialog(this, "No location").text("Choose the station you leave from, or allow the location in the phone's Settings.").key("CHOOSE ONE", filled = true) { look(true) }.show()
    }

    // ---- Places ----

    private fun places(root: LinearLayout) {
        header(root, city.word, ".go", Key(this, "+ FAVOURITE", filled = true) { look(false) })
        root.add(DottedRule(this))
        list = root.add(RetroList(this).apply {
            adapter = rows
            setOnItemClickListener { _, _, i, _ -> selected = i; if (i == 0) askWhere() else if (i <= places.size) open(places[i - 1]) else look(false) }
            setOnItemLongClickListener { _, _, i, _ -> selected = i; if (i == 0) askWhere() else if (i <= places.size) menu(i - 1); true }
        }, h = 0, weight = 1f)
        root.add(mono(this, "timetables: transitous.org", 9.5, Theme.dim).oneLine(), l = 12, r = 12, t = 4, b = 7)
        list!!.startAt(selected.coerceIn(0, rows.count - 1).let { if (it == 0 && places.isNotEmpty() && start != null) 1 else it })
        locate()
    }

    private fun menu(i: Int) {
        val s = places[i]; val d = RetroDialog(this, s.name).key("DEPARTURES", filled = true) { open(s) }
        if (i > 0) d.key("MOVE UP") { places = places.toMutableList().apply { add(i - 1, removeAt(i)) }; selected--; save(); rebuild() }
        d.key("LEAVE FROM HERE") { fixed = s; save(); rebuild() }.key("REMOVE") { places = places - s; save(); rebuild() }.show()
    }

    private fun open(s: Station) {
        to = s; swapped = false; time = ""; trips = emptyList(); chosen = 0; state = "Finding you…"; trouble = false; go(Page.TRIPS)
        // The station of the last time will do until the phone knows better: inside a building that can take a while.
        val soon = start; if (soon != null) { from = soon; fetch() }
        locate { if (page == Page.TRIPS && to == s && (soon == null || start?.id != soon.id)) { if (!swapped) from = start; if (from == null) { state = where.ifEmpty { "Where from?" }; trouble = true; paint() } else fetch() } }
    }

    // ---- Changing an end on the departures ----

    /** Your favourites for one end of the trip; for the one that follows you, the nearest station too. */
    private fun change(leaving: Boolean) {
        val now = if (leaving) a else b; val mine = leaving != swapped   // the end that is where you are, not where you go
        val d = RetroDialog(this, if (leaving) "Leave from" else "Go to")
        if (leaving) d.key("THE NEAREST STATION") {
            val goal = b; fixed = null; near = emptyList(); nearAt = 0L; insist = true; save()
            if (timetable.mayLocate(this)) { from = null; goal?.let(::open) } else { page = Page.PLACES; rebuild(); requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1) }
        }
        ((if (mine && leaving) near.take(3) else emptyList()) + places).distinctBy { it.id }.filter { it.id != now?.id }.forEach { s -> d.key(s.name.uppercase()) { put(leaving, s) } }
        if (!leaving) d.key("+ FAVOURITE…") { look(false) { s -> if (places.none { it.id == s.id }) { places = places + s; save() }; put(false, s) } }
        d.key("ANOTHER STATION…") { look(true) { s -> put(leaving, s) } }.show()
    }

    private fun put(leaving: Boolean, s: Station) {
        page = Page.TRIPS
        if (s.id == (if (leaving) b else a)?.id) swapped = !swapped      // the other end: then it is the way back
        else if (leaving != swapped) { from = s; if (!swapped) { fixed = s; save() } }
        else { if (from == null) return open(s); to = s; selected = places.indexOfFirst { it.id == s.id } + 1 }
        trips = emptyList(); chosen = 0; asked++; rebuild(); fetch()
    }

    /** The next or the previous favourite, whichever way the trip goes. */
    private fun turn(d: Int) {
        val l = places.filter { it.id != from?.id }; if (l.isEmpty()) return
        val i = l.indexOfFirst { it.id == to?.id }
        val s = if (i < 0) l[if (d > 0) 0 else l.size - 1] else l[(i + d + l.size) % l.size]
        if (s.id != to?.id) put(swapped, s)
    }

    /** One end of the trip, as a line that inks under the focus and can be tapped. */
    private fun end(tag: String, size: Number, bold: Boolean, more: String, tap: () -> Unit): Pair<View, TextView> {
        val r = row(this).apply { pad(12, 4); isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false; setOnClickListener { tap() } }
        val n = r.add(mono(this, tag, if (wide) 10 else 11, Theme.dim, true), w = if (wide) 28 else 36); val t = r.add(sans(this, "", if (wide) 14 else size, bold = bold).oneLine().apply { if (wide) maxLines = 2 }, w = 0, weight = 1f); val m = r.add(mono(this, more, 11, Theme.dim, true), w = WRAP, l = 6)
        r.setOnFocusChangeListener { _, hot -> r.setBackgroundColor(if (hot) Theme.ink else android.graphics.Color.TRANSPARENT); t.setTextColor(if (hot) Theme.paper else Theme.ink); n.setTextColor(Theme.dim); m.setTextColor(if (hot) Theme.paper else Theme.dim) }
        return r to t
    }

    // ---- Find a station ----

    private fun look(start: Boolean, what: ((Station) -> Unit)? = null) { forStart = start; then = what; found = emptyList(); go(Page.FIND) }
    private fun leaveFind() { val back = then != null; then = null; go(if (back) Page.TRIPS else Page.PLACES) }


    private fun find(root: LinearLayout) {
        header(root, if (then != null) "station" else if (forStart) "from" else "to", ".go", Key(this, "Back", Duo.TOOLBAR_BACK) { leaveFind() }); root.add(DottedRule(this))
        lateinit var f: EditText
        val note = sans(this, city.hint, 14, Theme.dim).apply { pad(12, 4) }
        var last = ""
        fun look() {
            val q = f.text.toString().trim(); if (q.length < 2 || q == last) return
            last = q
            timetable.search(q) { r -> if (last != q || page != Page.FIND) return@search
                found = r ?: emptyList(); rows.notifyDataSetChanged(); note.text = if (r == null) "No connection." else "Nothing called “$q”."; note.visibility = if (found.isEmpty()) View.VISIBLE else View.GONE }
        }
        val soon = Runnable { look() }
        f = root.add(field(this, "Station", "", EditorInfo.IME_ACTION_SEARCH) { look(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(f.windowToken, 0); list?.requestFocus() }, l = 12, r = 12, t = 8, b = 4)
        f.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { f.removeCallbacks(soon); f.postDelayed(soon, if ((f as? Typing)?.tapping == true) 1100 else 450) }
        })
        root.add(note)
        list = root.add(RetroList(this).apply { adapter = rows; setOnItemClickListener { _, _, i, _ -> take(found[i]) } }, h = 0, weight = 1f)
        f.keysStartHere()
    }

    private fun take(s: Station) {
        then?.let { then = null; return it(s) }
        if (forStart) { fixed = s; selected = 0 } else { if (places.none { it.id == s.id }) places = places + s; selected = places.indexOfFirst { it.id == s.id } + 1 }
        save(); go(Page.PLACES)
    }

    // ---- Trains ----

    private val a get() = if (swapped) to else from
    private val b get() = if (swapped) from else to

    private fun fetch(more: Boolean = false) {
        val f = a ?: return; val t = b ?: return; val n = ++asked; val p = if (more) next else ""
        if (f.id == t.id) { state = "You are there already."; trouble = true; trips = emptyList(); return paint() }
        if (trips.isEmpty()) state = "Loading…"; trouble = false; stale = false; paint()
        fun ask(s: Station, others: List<Station>) {
            timetable.trips(s, t, p, time) { r, bad -> val l = r?.trips
                if (n != asked || page == Page.PLACES || isDestroyed) return@trips
                // A stop nothing leaves from gives way to the next one near you.
                if (l == null && bad == Trouble.NO_TRIPS && others.isNotEmpty() && !more) return@trips ask(others[0], others.drop(1))
                if (l != null) {
                    if (!swapped && s != from) { from = s }
                    val keep = trips.getOrNull(chosen)?.key
                    trips = if (more) (trips + l).distinctBy { it.key } else l; pages = if (more) pages + 1 else 0; next = r.later; state = ""
                    if (!more && keep != null) chosen = maxOf(0, trips.indexOfFirst { it.key == keep })
                } else if (trips.isNotEmpty() && bad == Trouble.NETWORK) stale = true   // what is there stays, and is asked for again
                else { trouble = true; state = when (bad) { Trouble.NETWORK -> "No connection"; else -> "Nothing found" } }
                paint()
            }
        }
        ask(f, if (!swapped && fixed == null) near.drop(1).take(2) else emptyList())
    }

    private fun trips(root: LinearLayout) {
        header(root, city.word, ".go", Key(this, "Refresh", Duo.TOOLBAR_REFRESH) { fetch() }, Key(this, "Back", Duo.TOOLBAR_BACK) { go(Page.PLACES) })
        // The arrows show on the end they turn, once there is something to turn to.
        val n = places.indexOfFirst { it.id == to?.id } + 1; val more = if (places.count { it.id != from?.id } > 1 || n == 0 && places.isNotEmpty()) "‹ ${if (n > 0) n else "–"}/${places.size} ›" else ""
        halves(root, .82f, { a ->
        val (up, start) = end("FROM", 14, false, if (swapped) more else "") { change(true) }; a.add(up); say = start
        val (down, goal) = end("TO", 19, true, if (swapped) "" else more) { change(false) }; a.add(down); goal.text = b?.name ?: ""
        board = a.add(DotView(this, 72, 11), l = 12, r = 12, t = 4, b = 7)
        }) { b ->
        if (!wide) b.add(DottedRule(this))
        list = b.add(RetroList(this).apply {
            adapter = rows
            setOnItemClickListener { _, _, i, _ -> chosen = i; if (i < trips.size) { trip = trips[i]; go(Page.LEGS) } else fetch(true) }
        }, h = 0, weight = 1f)
        }
        list!!.startAt(chosen); paint()
    }

    /** The departure board: the next train that hasn't gone, as minutes to go and platform. */
    private fun paint() { rows.notifyDataSetChanged(); gone = trips.count { it.gone }; board() }
    private var gone = 0; private var stale = false
    private fun board() {
        if (page != Page.TRIPS) return
        // The keys start on the trains as soon as there are any.
        if (trips.isEmpty()) waiting = true else if (waiting) { waiting = false; chosen = trips.indexOfFirst { !it.gone }.coerceAtLeast(0); list?.startAt(chosen) }
        var said = (a?.name ?: "…") + (if (time.isEmpty()) "" else " · at $time") + if (stale) " · offline" else ""
        val g = board?.grid ?: return; g.clear()
        val t = trips.firstOrNull { !it.gone }
        if (t == null || state.isNotEmpty()) {
            val s = when { state.isEmpty() -> if (trips.isEmpty()) "" else "ALL GONE"; state == "Loading…" -> "LOADING..."; state == "Finding you…" -> "WHERE?"; state == "No connection" -> "OFFLINE"; else -> "NO TRIPS" }
            g.centered(s, 2, if (trouble) DotGrid.HOT else DotGrid.HALF)
            if (trouble) said = state
        } else {
            val m = ((t.ride.from.at + t.ride.from.late * 60 - System.currentTimeMillis() / 1000) / 60).toInt()
            g.text(if (m < 1) "NOW" else if (m < 100) "$m MIN" else t.ride.from.time, 1, 2, if (m < 5) DotGrid.HOT else DotGrid.INK)
            if (t.ride.from.platform.isNotEmpty()) { val p = "PL${t.ride.from.platform.take(3)}"; g.text(p, g.cols - DotGrid.width(p) - 1, 2, DotGrid.INK) }
        }
        if (say?.text?.toString() != said) say?.text = said
        board?.contentDescription = said; board?.show()
    }

    override fun moreActions(): List<Pair<String, () -> Unit>> = (if (page != Page.TRIPS) emptyList() else listOf(
        "THE OTHER WAY" to { swapped = !swapped; trips = emptyList(); chosen = 0; rebuild(); fetch() },
        (if (time.isEmpty()) "AT ANOTHER TIME…" else "NOW") to { if (time.isEmpty()) askTime() else { time = ""; trips = emptyList(); fetch() } },
        "LEAVE FROM…" to { change(true) }, "GO TO…" to { change(false) })) + ("SOURCES" to ::sources)

    /** Whose data this is: Transitous asks for a link to its sources, the map for its licence. */
    private fun sources() {
        RetroDialog(this, "Sources").text("Trips, timetables and delays: Transitous, which joins the open data of the operators.${if (city.credits.isEmpty()) "" else "\n\n" + city.credits}\n\nMap and walks: © OpenStreetMap contributors, under the Open Database Licence.\n\nThis app is independent and not made by any operator.")
            .key("TRANSITOUS") { browse("https://transitous.org/sources/") }.key("OPENSTREETMAP") { browse("https://www.openstreetmap.org/copyright") }.key("CLOSE", filled = true) {}.show()
    }

    private fun askTime() {
        lateinit var d: RetroDialog; lateinit var f: EditText
        val done = {
            val s = f.text.toString().filter { it.isDigit() }.ifEmpty { "99" }.let { if (it.length <= 2) it + "00" else it }.padStart(4, '0')
            if (s.take(2).toInt() < 24 && s.takeLast(2).toInt() < 60 && s.length == 4) { time = s.take(2) + ":" + s.takeLast(2); trips = emptyList(); chosen = 0; fetch() }
        }
        f = field(this, "1830", "") { d.dismiss(); done() }.apply { inputType = InputType.TYPE_CLASS_NUMBER }
        d = RetroDialog(this, "Leave today at (${city.name} time)").view(f).key("OK", filled = true) { done() }.withKeyboard(); d.show()
    }

    // ---- One trip, leg by leg ----

    private fun legs(root: LinearLayout) {
        val t = trip ?: return go(Page.TRIPS)
        header(root, "trip", ".go", Key(this, "Back", Duo.TOOLBAR_BACK) { go(Page.TRIPS) })
        root.add(mono(this, listOf(long(t.minutes), if (t.changes == 0) "direct" else if (t.changes == 1) "1 change" else "${t.changes} changes").joinToString(" · ").uppercase(), 11, Theme.dim, true), l = 12, r = 12, t = 2, b = 7)
        root.add(DottedRule(this))
        val body = column(this).apply { pad(12, 10) }
        val scroll = root.add(ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = true; addView(body) }, h = 0, weight = 1f)
        t.legs.forEachIndexed { i, l ->
            val walk = l.line.isEmpty()
            if (walk) { if (l.minutes > 0 || t.legs.size == 1) body.add(sans(this, "Walk ${maxOf(1, l.minutes)} min" + if (i == t.legs.size - 1 || t.legs.size == 1) " to ${l.to.name}" else "", 14, Theme.dim), l = 70, t = 2, b = 12); return@forEachIndexed }
            stop(body, l.from, true)
            val mid = row(this)
            mid.add(View(this), w = 50); mid.add(Line(this, 0), w = 14, h = 34)
            mid.add(badge(l.line, Theme.ink, Theme.paper), w = WRAP, l = 6, r = 7); mid.add(sans(this, l.towards, 13, Theme.dim).oneLine(), w = 0, weight = 1f)
            body.add(mid)
            stop(body, l.to, false)
            body.add(View(this), h = 12)
        }
        scroll.keysStartHere()
    }

    private fun stop(body: LinearLayout, s: Stop, first: Boolean) {
        val r = row(this)
        val when_ = r.add(column(this), w = 50); when_.add(mono(this, s.time, 15, bold = true)); if (s.late > 0) when_.add(mono(this, "+${s.late} min", 10, Theme.accent, true), t = 1)
        r.add(Line(this, if (first) 1 else 2), w = 14, h = 26)
        r.add(sans(this, s.name, 15.5, bold = true).apply { maxLines = 2 }, w = 0, weight = 1f, l = 6)
        if (s.platform.isNotEmpty()) r.add(mono(this, "Pl ${s.platform}", 12, bold = true), w = WRAP, l = 6)
        body.add(r)
    }

    private fun badge(s: String, ink: Int, paper: Int) = mono(this, s, 11, paper, true).apply { setBackgroundColor(ink); pad(5, 3) }
    private fun long(m: Int) = if (m < 60) "$m min" else "%d h %02d".format(m / 60, m % 60)

    // ---- Rows ----

    private val rows = object : BaseAdapter() {
        override fun getCount() = when (page) { Page.PLACES -> places.size + if (places.isEmpty()) 2 else 1; Page.FIND -> found.size; else -> if (trips.isEmpty()) 0 else trips.size + 1 }
        override fun getItem(i: Int): Any = i
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, v: View?, p: ViewGroup): View = when {
            page == Page.PLACES && i == 0 -> two("FROM", start?.name ?: "Where from?", if (fixed != null) "chosen by you" else if (start != null) (if (nearAt == 0L) if (looking) "last time · finding you…" else "last time" else "nearest") + (near.first().metres.takeIf { it >= 0 }?.let { " · ${if (it < 1000) "$it m" else "%.1f km".format(it / 1000.0)}" } ?: "") else where)
            page == Page.PLACES && places.isEmpty() -> two("TO", "Add a favourite", "A place you often go to")
            page == Page.PLACES -> two("$i", places[i - 1].name, null)
            page == Page.FIND -> two(null, found[i].name, found[i].kind.ifEmpty { null })
            i == trips.size -> two(null, "Later", null)
            else -> train(trips[i])
        }
    }

    private fun two(tag: String?, name: String, about: String?): View {
        val r = ListRow(this); r.pad(12, if (about == null) 11 else 8)
        val n = tag?.let { r.add(mono(this, it, 11, bold = true), w = 36) }
        val w = r.add(column(this), w = 0, weight = 1f); val t = w.add(sans(this, name, 17, bold = true).oneLine()); val s = about?.let { w.add(sans(this, it, 12.5).oneLine(), t = 2) }
        r.look = { hot -> t.setTextColor(if (hot) Theme.paper else Theme.ink); s?.setTextColor(Theme.dim); n?.setTextColor(if (tag == "FROM" || tag == "TO") Theme.dim else Theme.accent) }
        return r
    }

    private fun train(t: Trip): View {
        val r = ListRow(this); r.pad(12, 7); val f = t.ride.from; val gone = t.gone
        val left = r.add(column(this), w = 0, weight = 1f)
        val top = left.add(row(this)); val dep = top.add(mono(this, f.time, if (wide) 17 else 20, bold = true), w = WRAP); val late = if (f.late > 0) top.add(mono(this, "+${f.late}", if (wide) 10 else 12, bold = true), w = WRAP, l = if (wide) 2 else 4) else null
        val arr = top.add(mono(this, if (wide) "→${t.arrives.time}" else "→ ${t.arrives.time}", if (wide) 11 else 13).oneLine(), w = WRAP, l = if (wide) 4 else 8)
        val about = left.add(sans(this, if (gone) "Departed" else listOf(long(t.minutes), if (t.changes == 0) "direct" else if (t.changes == 1) "1 change" else "${t.changes} changes", if (t.ride.live) "live" else "").filter { it.isNotEmpty() }.joinToString(" · "), 12.5), t = 3)
        val right = r.add(column(this).apply { gravity = Gravity.END }, w = WRAP)
        val line = right.add(badge(t.ride.line.ifEmpty { "Walk" }, Theme.ink, Theme.paper), w = WRAP); val pl = right.add(mono(this, if (f.platform.isEmpty()) "" else "Pl ${f.platform}", 12, bold = true), w = WRAP, t = 4)
        r.look = { hot ->
            val c = if (gone) Theme.dim else if (hot) Theme.paper else Theme.ink
            dep.setTextColor(c); arr.setTextColor(if (gone) Theme.dim else c); pl.setTextColor(c); about.setTextColor(Theme.dim); late?.setTextColor(Theme.accent)
            line.setBackgroundColor(c); line.setTextColor(if (hot) Theme.ink else Theme.paper)
        }
        return r
    }

    // ---- Keys and life ----

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (page == Page.PLACES && code in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9) { places.getOrNull(code - KeyEvent.KEYCODE_1)?.let { selected = code - KeyEvent.KEYCODE_1 + 1; open(it) }; return true }
        if (page == Page.LEGS && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val i = trips.indexOfFirst { it.key == trip?.key }.coerceAtLeast(0) + if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1; trips.getOrNull(i)?.let { chosen = i; trip = it; rebuild() }; return true
        }
        if (page == Page.TRIPS && currentFocus !is Key && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) { if (e.repeatCount == 0) turn(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1); return true }
        return super.onKeyDown(code, e)
    }
    override fun mainAction() { if (page == Page.TRIPS) fetch() else super.mainAction() }

    private var waiting = true
    private var beats = 0
    /** On the clock's own tens, so that a minute is over when it is over. */
    private fun soon() = 10_000 - System.currentTimeMillis() % 10_000
    /** The minutes tick by themselves; the delays are asked for once a minute, less often while the next train is far off. */
    private val beat = object : Runnable { override fun run() { if (page == Page.TRIPS) {
        val far = (trips.firstOrNull { !it.gone }?.ride?.from?.at ?: 0) - System.currentTimeMillis() / 1000 > 1800
        if (++beats % (if (far) 18 else 6) == 0 && trips.isNotEmpty() && time.isEmpty() && pages == 0 && !trouble) fetch()
        else if (trips.count { it.gone } != gone) paint() else board() }
        window.decorView.postDelayed(this, soon()) } }
    override fun onResume() { super.onResume(); window.decorView.removeCallbacks(beat); window.decorView.postDelayed(beat, soon()); 
        // After a while the phone is somewhere else, and the time asked for has passed.
        val long = left != 0L && System.currentTimeMillis() - left > 15 * 60_000; if (long) time = ""
        val goal = to
        if (page == Page.PLACES || waiters.isNotEmpty()) locate() else if (page == Page.TRIPS && goal != null) { if (long && !swapped) open(goal) else if (trips.isNotEmpty()) fetch() } }
    private var left = 0L
    override fun onPause() { super.onPause(); window.decorView.removeCallbacks(beat); left = System.currentTimeMillis(); giveUp?.let { it(); giveUp = null; looking = false } }

    @Deprecated("Deprecated in Java") override fun onBackPressed() { when (page) { Page.LEGS -> go(Page.TRIPS); Page.PLACES -> @Suppress("DEPRECATION") super.onBackPressed(); Page.FIND -> leaveFind(); else -> { asked++; go(Page.PLACES) } } }
}

/** A piece of the route's line: 0 all through, 1 its first stop, 2 its last. */
private class Line(c: Context, private val what: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f; val w = u(1.5)
        p.color = Theme.ink; c.drawRect(x - w, if (what == 1) y else 0f, x + w, if (what == 2) y else height.toFloat(), p)
        if (what > 0) { p.color = if (what == 2) Theme.accent else Theme.ink; c.drawCircle(x, y, u(5).toFloat(), p); p.color = Theme.paper; c.drawCircle(x, y, u(2).toFloat(), p) }
    }
}
