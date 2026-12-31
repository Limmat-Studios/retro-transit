package com.limmatstudios.sidephone.london

import retro.transit.City
import retro.transit.TransitActivity

class MainActivity : TransitActivity(City("London", "london", 51.5074, -0.1278, 32.0, "Europe/London", "Type a Tube or train station, or a bus stop.", metro = "Tube", words = mapOf("airport" to "heathrow"), also = "underground",
    credits = "Tube, DLR and bus timetables: Transport for London and the Bus Open Data Service, under the Open Government Licence."))
