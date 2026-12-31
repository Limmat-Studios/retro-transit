package retro.transit

import java.time.ZoneId

/**
 * One town and what is particular to it. [reach] is how far from its middle, in kilometres, a stop still belongs to it.
 * [skip] names timetables that repeat another one's stations. [metro] is what people there call it.
 * [words] turns what a visitor types into what the signs say. [also] is asked for as well, where stations hide behind bus stops.
 */
class City(val name: String, val word: String, val lat: Double, val lon: Double, val reach: Double, zone: String, val hint: String,
           val skip: List<String> = emptyList(), val latin: Boolean = false, val metro: String = "metro",
           val words: Map<String, String> = emptyMap(), val also: String = "", val credits: String = "") {
    val zone: ZoneId = ZoneId.of(zone)
}
