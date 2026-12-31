package com.limmatstudios.sidephone.barcelona

import retro.transit.City
import retro.transit.TransitActivity

class MainActivity : TransitActivity(City("Barcelona", "barcelona", 41.3900, 2.1500, 35.0, "Europe/Madrid", "Type a metro, train, tram or bus stop.", words = mapOf("airport" to "aeroport"),
    credits = "Metro and bus timetables: TMB. Trains: Renfe and FGC."))
