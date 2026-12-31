package retro.transit

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import retro.Where
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.hypot

/** [code] is the timetable's own name for the stop; when a new edition drops it, the place on the map still finds the stop. */
data class Station(val name: String, val code: String, val lat: Double, val lon: Double, val kind: String = "", val rail: Boolean = false, val metres: Int = -1) {
    val id get() = "$name %.2f,%.2f".format(java.util.Locale.ROOT, lat, lon)
}
class Stop(val name: String, val time: String, val at: Long, val late: Int, val platform: String) { fun called(n: String) = Stop(n, time, at, late, platform) }
/** [line] is empty for a walk. [live] when the operator says where the train really is. */
class Leg(val from: Stop, val to: Stop, val line: String, val towards: String, val minutes: Int, val live: Boolean)
class Trip(val legs: List<Leg>, val changes: Int, val minutes: Int, val arrives: Stop) {
    /** The first train or bus: a trip that opens with a walk leaves when its ride does. */
    val ride = legs.firstOrNull { it.line.isNotEmpty() } ?: legs.first()
    val gone get() = leaves * 1000 < System.currentTimeMillis()
    val leaves get() = ride.from.at + ride.from.late * 60
    val there get() = arrives.at + arrives.late * 60
    val key get() = legs.joinToString("|") { "${it.from.at}${it.line}" }
}
class Answer(val trips: List<Trip>, val later: String)
enum class Trouble { NETWORK, NO_TRIPS }

/** Trips and stops from Transitous (transitous.org), which joins the open timetables of the world's operators. */
class Timetable(private val city: City, private val agent: String) {
    private val main = Handler(Looper.getMainLooper())

    private fun <T> later(work: () -> T, done: (T) -> Unit) = Thread { val r = work(); main.post { done(r) } }.start()

    /** Null without a connection; empty when the server doesn't know what is asked for. */
    private fun get(path: String): String? = try {
        val h = URL("https://api.transitous.org/api/$path").openConnection() as HttpURLConnection
        h.connectTimeout = 10_000; h.readTimeout = 20_000; h.setRequestProperty("User-Agent", agent)
        try { if (h.responseCode == 200) h.inputStream.use { it.readBytes().decodeToString() } else if (h.responseCode in 400..404) "" else null } finally { h.disconnect() }
    } catch (_: Exception) { null }
    private fun list(path: String) = get(path)?.let { try { JSONArray(it).all() } catch (_: Exception) { null } }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun JSONObject.text(k: String) = if (isNull(k)) "" else optString(k)
    private fun JSONArray?.all() = if (this == null) emptyList() else List(length()) { optJSONObject(it) }.filterNotNull()

    private fun metres(aLat: Double, aLon: Double, bLat: Double, bLon: Double) = (hypot(aLat - bLat, (aLon - bLon) * cos(Math.toRadians(aLat))) * 111_320).toInt()
    fun covers(l: Location) = metres(city.lat, city.lon, l.latitude, l.longitude) < city.reach * 1000

    private fun station(o: JSONObject, id: String, from: Location? = null): Station? {
        val modes = o.optJSONArray("modes")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList()
        val lat = o.optDouble("lat"); val lon = o.optDouble("lon")
        if (modes.isEmpty() || city.skip.any { id.startsWith(it) } || metres(city.lat, city.lon, lat, lon) > city.reach * 1000) return null
        val kinds = modes.map(::kind).distinct().sortedBy { ORDER.indexOf(it) }
        return Station(tidy(o.text("name")), id, lat, lon, kinds.joinToString(" · ") { if (it == "metro") city.metro else it }, kinds[0] in ORDER.take(2), from?.let { metres(it.latitude, it.longitude, lat, lon) } ?: -1)
    }
    private fun kind(m: String) = when (m) { "SUBWAY" -> "metro"; "TRAM" -> "tram"; "BUS", "COACH", "ODM" -> "bus"; "FERRY" -> "ferry"; "FUNICULAR", "AERIAL_LIFT", "CABLE_CAR" -> "funicular"; else -> "train" }

    /** One place under one name: the same station comes once from every operator that calls there. */
    private fun once(l: List<Station>) = l.fold(ArrayList<Station>()) { out, s ->
        if (out.none { it.name.equals(s.name, true) && metres(it.lat, it.lon, s.lat, s.lon) < 400 }) out += s; out }

    /** Null without a connection. Stations come ahead of bus stops that are called much the same. */
    fun search(q: String, done: (List<Station>?) -> Unit) = later({
        val typed = plain(q).split(' ').filter { it.isNotEmpty() }; val said = typed.joinToString(" ") { city.words[it] ?: it }
        fun ask(t: String) = list("v1/geocode?type=STOP&language=en&placeBias=50&place=${city.lat},${city.lon}&text=" + enc(t))?.mapNotNull { station(it, it.text("id")) }
        val more = if (city.also.isEmpty()) emptyList() else ask("$said ${city.also}").orEmpty()
        // A station of just that name comes first, then the names that hold every word typed, and stations ahead of bus stops; the merely similar ones last.
        ask(said)?.let { l ->
            fun fits(s: Station) = plain(s.name).split(' ').let { n -> said.split(' ').all { w -> n.any { it.startsWith(w) } } }
            once((more.filter(::fits) + l).sortedBy { if (it.rail && plain(it.name) == said) -1 else (if (fits(it)) 0 else 2) + if (it.rail) 0 else 1 })
        }
    }, done)

    private fun plain(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** What is around, metro and train ahead of trams and buses. Empty when the phone isn't in this town. */
    fun near(l: Location, done: (List<Station>?) -> Unit) = later({
        if (!covers(l)) emptyList() else {
            val h = 1500 / 111_320.0; val w = h / cos(Math.toRadians(l.latitude))
            list("v1/map/stops?language=en&min=${l.latitude - h},${l.longitude - w}&max=${l.latitude + h},${l.longitude + w}")
                ?.mapNotNull { station(it, it.text("parentId").ifEmpty { it.text("stopId") }, l) }?.sortedBy { it.metres }?.let(::once)?.let { a -> a.filter { it.rail }.take(5) + a.filter { !it.rail }.take(5) }
        }
    }, done)

    /** [time] as HH:MM in the town, or empty for now; [page] is what the last answer gave for going on. */
    fun trips(from: Station, to: Station, page: String, time: String, done: (Answer?, Trouble?) -> Unit) = later({
        val at = if (time.isEmpty()) "" else "&time=" + enc(ZonedDateTime.now(city.zone).with(LocalTime.parse(time)).toInstant().toString())
        fun ask(a: String, b: String) = get("v5/plan?fromPlace=" + enc(a) + "&toPlace=" + enc(b) + "&numItineraries=5&detailedLegs=false&detailedTransfers=false&language=en&maxPreTransitTime=900&maxPostTransitTime=900" + at + (if (page.isEmpty()) "" else "&pageCursor=" + enc(page)))
        val o = ask(from.code, to.code).let { if (it == "") ask("${from.lat},${from.lon}", "${to.lat},${to.lon}") else it }?.let { try { JSONObject(it) } catch (_: Exception) { null } }
        val l = o?.optJSONArray("itineraries").all().mapNotNull { try { trip(it, from, to) } catch (_: Exception) { null } }.filter { t -> t.legs.any { it.line.isNotEmpty() } }.distinctBy { it.key }.sortedBy { it.ride.from.at }.let(::worth)
        if (o == null) null to Trouble.NETWORK else if (l.isEmpty()) null to Trouble.NO_TRIPS else Answer(l, o.text("nextPageCursor")) to null
    }) { (l, t) -> done(l, t) }

    /** Without the trips another one beats: it leaves no sooner and is there five minutes earlier, or at the same time with fewer changes. */
    private fun worth(l: List<Trip>) = l.filter { t -> l.none { u -> u !== t && u.leaves >= t.leaves && (u.there <= t.there - 300 || u.there <= t.there && u.changes < t.changes) } }

    /** The way from a stop's middle to its platform is no walk worth a line. */
    private fun trip(c: JSONObject, start: Station, goal: Station): Trip {
        val all = c.getJSONArray("legs").all().filter { !it.optBoolean("cancelled") }.map { s ->
            val walk = s.text("mode") == "WALK"
            val a = stop(s.getJSONObject("from"), s, "startTime", "scheduledStartTime"); val b = stop(s.getJSONObject("to"), s, "endTime", "scheduledEndTime")
            Leg(a, b, if (walk) "" else line(s), tidy(s.text("headsign")), ((b.at - a.at) / 60).toInt(), s.optBoolean("realTime"))
        }
        val named = all.mapIndexed { i, l -> Leg(if (i == 0 && l.line.isEmpty()) l.from.called(start.name) else l.from, if (i == all.lastIndex && l.line.isEmpty()) l.to.called(goal.name) else l.to, l.line, l.towards, l.minutes, l.live) }
        val legs = named.filterIndexed { i, l -> l.line.isNotEmpty() || l.minutes > 3 || i != 0 && i != named.lastIndex }.ifEmpty { named }
        val rides = legs.count { it.line.isNotEmpty() }; val first = legs.first { it.line.isNotEmpty() }; val end = legs.last()
        return Trip(legs, maxOf(0, rides - 1), ((end.to.at + end.to.late * 60 - first.from.at - first.from.late * 60) / 60).toInt(), end.to)
    }

    private fun stop(o: JSONObject, leg: JSONObject, real: String, plan: String): Stop {
        val now = Instant.parse(leg.text(real)).epochSecond; val at = leg.text(plan).ifEmpty { leg.text(real) }.let { Instant.parse(it).epochSecond }
        return Stop(tidy(o.text("name")), CLOCK.format(Instant.ofEpochSecond(at).atZone(city.zone)), at, maxOf(0, ((now - at) / 60).toInt()), o.text("track"))
    }

    /** "L3", "A", "Victoria"; a train without a public name is just a train. */
    private fun line(s: JSONObject): String {
        val n = latin(s.text("routeShortName").ifEmpty { s.text("displayName") }); val kind = kind(s.text("mode"))
        return when { n.isEmpty() || n.length > 5 && n.all { it.isDigit() } -> kind.replaceFirstChar { it.uppercase() }; kind == "bus" && n.length <= 5 -> "Bus $n"; kind == "tram" && n.all { it.isDigit() } -> "Tram $n"; else -> n }
    }

    /** What every sign leaves out, and names shouted by the timetable said normally. */
    private fun tidy(s: String): String {
        val t = latin(s).removeSuffix(" Underground Station").removeSuffix(" DLR Station").removeSuffix(" Rail Station")
        return if (t.length > 4 && t.none { it.isLowerCase() }) t.lowercase().replace(Regex("(^|[\\s/(.\\-])(\\p{L})")) { it.groupValues[1] + it.groupValues[2].uppercase() } else t
    }
    /** "(普通 Local) 浅草 Asakusa" is "(Local) Asakusa" to those who can't read it; a name with nothing else stays. */
    private fun latin(s: String): String {
        if (!city.latin) return s.trim()
        val t = s.replace(Regex("[\\u3000-\\u30ff\\u3400-\\u9fff\\uff00-\\uffef]+"), " ").replace(Regex("\\s+"), " ").replace("( ", "(").trim(' ', '·', '-')
        return if (t.any { it.isLetterOrDigit() }) t else s.trim()
    }

    fun mayLocate(c: Context) = Where.may(c)
    fun locate(c: Context, force: Boolean, done: (Location?) -> Unit) = Where.locate(c, force, done)

    private companion object {
        val ORDER = listOf("metro", "train", "tram", "funicular", "ferry", "bus")
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
