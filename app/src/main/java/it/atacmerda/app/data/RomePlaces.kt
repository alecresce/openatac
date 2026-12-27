package it.atacmerda.app.data

/**
 * Curated landmarks of central Rome used for place search and as default planner endpoints.
 * They are real coordinates, independent from the GTFS feed.
 */
object RomePlaces {
    /** Fallback map/planner reference point until the device location is used explicitly. */
    val defaultPosition = LatLng(41.8956, 12.4822) // Piazza Venezia

    val landmarks: List<Place> = listOf(
        Place("lm-venezia", "Piazza Venezia", "Centro storico", LatLng(41.8956, 12.4822), PlaceKind.LANDMARK),
        Place("lm-termini", "Roma Termini", "Stazione · hub Metro A/B e bus", LatLng(41.9010, 12.5012), PlaceKind.LANDMARK),
        Place("lm-colosseo", "Colosseo", "Anfiteatro Flavio · Metro B", LatLng(41.8902, 12.4922), PlaceKind.LANDMARK),
        Place("lm-san-pietro", "San Pietro", "Basilica di San Pietro", LatLng(41.9022, 12.4539), PlaceKind.LANDMARK),
        Place("lm-san-giovanni", "San Giovanni in Laterano", "Basilica · Metro A/C", LatLng(41.8859, 12.5055), PlaceKind.LANDMARK),
        Place("lm-trastevere", "Trastevere", "Rione di Trastevere", LatLng(41.8892, 12.4700), PlaceKind.LANDMARK),
        Place("lm-testaccio", "Testaccio", "Quartiere e mercato", LatLng(41.8762, 12.4752), PlaceKind.LANDMARK),
        Place("lm-eur", "EUR", "Quartiere EUR · Metro B", LatLng(41.8330, 12.4700), PlaceKind.LANDMARK),
        Place("lm-bologna", "Piazza Bologna", "Metro B/B1", LatLng(41.9135, 12.5205), PlaceKind.LANDMARK),
        Place("lm-pigneto", "Pigneto", "Metro C e vita di quartiere", LatLng(41.8868, 12.5285), PlaceKind.LANDMARK),
        Place("lm-popolo", "Piazza del Popolo", "Centro storico", LatLng(41.9107, 12.4764), PlaceKind.LANDMARK),
        Place("lm-campo-fiori", "Campo de' Fiori", "Centro storico", LatLng(41.8956, 12.4723), PlaceKind.LANDMARK),
        Place("lm-ostiense", "Roma Ostiense", "Treni · vicino a Piramide", LatLng(41.8726, 12.4782), PlaceKind.LANDMARK),
        Place("lm-cinecitta", "Cinecittà", "Studios e Metro A", LatLng(41.8527, 12.5717), PlaceKind.LANDMARK),
    )
}
