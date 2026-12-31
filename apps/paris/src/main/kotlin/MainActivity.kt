package com.limmatstudios.sidephone.paris

import retro.transit.City
import retro.transit.TransitActivity

class MainActivity : TransitActivity(City("Paris", "paris", 48.8566, 2.3522, 45.0, "Europe/Paris", "Type a metro, RER, tram or bus stop.", words = mapOf("airport" to "aeroport", "cdg" to "aeroport cdg"),
    credits = "Timetables and delays: Île-de-France Mobilités."))
