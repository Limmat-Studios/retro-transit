package com.limmatstudios.sidephone.tokyo

import retro.transit.City
import retro.transit.TransitActivity

class MainActivity : TransitActivity(City("Tokyo", "tokyo", 35.6850, 139.7300, 45.0, "Asia/Tokyo", "Type a station, in English or Japanese.", words = mapOf("airport" to "haneda airport"),
    skip = listOf("jp-japan-rail_"), latin = true))
