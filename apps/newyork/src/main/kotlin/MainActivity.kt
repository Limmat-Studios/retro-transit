package com.limmatstudios.sidephone.newyork

import retro.transit.City
import retro.transit.TransitActivity

class MainActivity : TransitActivity(City("New York", "newyork", 40.7400, -73.9400, 45.0, "America/New_York", "Type a subway or train station, or a bus stop.", metro = "subway", words = mapOf("square" to "sq", "jfk" to "howard beach", "airport" to "newark airport"),
    credits = "Subway, bus, Metro-North and Long Island Rail Road timetables: MTA."))
