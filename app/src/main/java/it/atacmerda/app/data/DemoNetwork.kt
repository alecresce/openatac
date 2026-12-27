package it.atacmerda.app.data

/**
 * Curated, hand-crafted DEMO network inspired by central Rome.
 * It is not an official ATAC dataset: geometries, timetables and vehicles are simulated.
 */
object DemoNetwork : TransitNetwork {
    override val isDemo: Boolean = true
    override val demoPosition = LatLng(41.8956, 12.4822) // Piazza Venezia

    private data class StopDraft(
        val id: String,
        val name: String,
        val position: LatLng,
        val lineIds: MutableSet<String> = LinkedHashSet(),
    )

    private class Builder {
        val stopDrafts = LinkedHashMap<String, StopDraft>()
        val lineDrafts = ArrayList<TransitLine>()

        fun s(id: String, name: String, lat: Double, lon: Double): StopOnLine {
            val draft = stopDrafts.getOrPut(id) { StopDraft(id, name, LatLng(lat, lon)) }
            return StopOnLine(id, draft.name, draft.position)
        }

        fun line(
            id: String,
            code: String,
            name: String,
            mode: TransitMode,
            headwaySeconds: Int,
            offsetSeconds: Int,
            speedKmh: Double,
            dwellSeconds: Int = 20,
            outbound: List<StopOnLine>,
        ) {
            val directions = listOf(
                buildDirection("$id-0", outbound, outbound.last().name, headwaySeconds, offsetSeconds, speedKmh, dwellSeconds),
                buildDirection("$id-1", outbound.reversed(), outbound.first().name, headwaySeconds, offsetSeconds + headwaySeconds / 2, speedKmh, dwellSeconds),
            )
            outbound.forEach { stopDrafts[it.stopId]?.lineIds?.add(id) }
            lineDrafts += TransitLine(id, code, name, mode, mode.color, mode.onColor, directions)
        }

        private fun buildDirection(
            id: String,
            stops: List<StopOnLine>,
            headsign: String,
            headwaySeconds: Int,
            offsetSeconds: Int,
            speedKmh: Double,
            dwellSeconds: Int,
        ): LineDirection {
            val (shape, stopIndexes) = Geo.smoothShape(stops.map { it.position })
            val shapeCumulative = Geo.cumulativeMeters(shape)
            val stopMeters = DoubleArray(stops.size) { shapeCumulative[stopIndexes[it]] }
            val speedMps = speedKmh / 3.6
            val stopSeconds = IntArray(stops.size)
            for (i in 1 until stops.size) {
                val segmentSeconds = ((stopMeters[i] - stopMeters[i - 1]) / speedMps).toInt()
                stopSeconds[i] = stopSeconds[i - 1] + segmentSeconds + (if (i < stops.size - 1) dwellSeconds else 0)
            }
            return LineDirection(
                id = id,
                headsign = headsign,
                stops = stops,
                shape = shape,
                shapeCumulativeMeters = shapeCumulative,
                stopCumulativeMeters = stopMeters,
                stopCumulativeSeconds = stopSeconds,
                totalSeconds = stopSeconds.last(),
                headwaySeconds = headwaySeconds,
                offsetSeconds = offsetSeconds % headwaySeconds,
            )
        }
    }

    private val built: Triple<List<TransitLine>, List<TransitStop>, Map<String, TransitLine>> by lazy {
        val b = Builder()
        with(b) {
            // ---------------------------------------------------------------- Metro A
            val termini = s("termini", "Termini", 41.9010, 12.5016)
            val repubblica = s("repubblica", "Repubblica", 41.9025, 12.4943)
            val nazionale = s("nazionale-quirinale", "Nazionale/Quirinale", 41.9002, 12.4901)
            val venezia = s("venezia", "Piazza Venezia", 41.8956, 12.4822)
            val argentina = s("argentina", "Largo di Torre Argentina", 41.8957, 12.4768)
            val chiesaNuova = s("chiesa-nuova", "Chiesa Nuova", 41.8982, 12.4698)
            val cavalleggeri = s("cavalleggeri", "Cavalleggeri/S. Pietro", 41.8996, 12.4593)
            val sanPietro = s("san-pietro", "San Pietro", 41.9022, 12.4575)
            val colosseo = s("colosseo", "Colosseo", 41.8894, 12.4923)
            val circoMassimo = s("circo-massimo", "Circo Massimo", 41.8835, 12.4884)
            val piramide = s("piramide", "Piramide", 41.8755, 12.4815)
            val sanGiovanni = s("san-giovanni", "San Giovanni", 41.8854, 12.5087)
            val manzoni = s("manzoni", "Manzoni", 41.8900, 12.5068)
            val reDiRoma = s("re-di-roma", "Re di Roma", 41.8817, 12.5144)
            val ponteLungo = s("ponte-lungo", "Ponte Lungo", 41.8770, 12.5194)
            val furioCamillo = s("furio-camillo", "Furio Camillo", 41.8717, 12.5227)
            val colliAlbani = s("colli-albani", "Colli Albani", 41.8687, 12.5299)
            val arcoTravertino = s("arco-di-travertino", "Arco di Travertino", 41.8666, 12.5361)
            val bologna = s("bologna", "Bologna", 41.9135, 12.5205)
            val tiburtina = s("tiburtina", "Tiburtina", 41.9107, 12.5295)
            val policlinico = s("policlinico", "Policlinico", 41.9090, 12.5088)
            val castroPretorio = s("castro-pretorio", "Castro Pretorio", 41.9057, 12.5057)
            val montiTiburtini = s("monti-tiburtini", "Monti Tiburtini", 41.9160, 12.5475)
            val eurFermi = s("eur-fermi", "EUR Fermi", 41.8285, 12.4707)
            val eurPalasport = s("eur-palasport", "EUR Palasport", 41.8311, 12.4665)
            val eurMagliana = s("eur-magliana", "EUR Magliana", 41.8345, 12.4635)
            val marconi = s("marconi", "Marconi", 41.8473, 12.4696)
            val basilicaSanPaolo = s("basilica-san-paolo", "Basilica San Paolo", 41.8552, 12.4780)
            val garbatella = s("garbatella", "Garbatella", 41.8650, 12.4840)
            val ostiense = s("ostiense", "Ostiense", 41.8760, 12.4830)
            val testaccio = s("testaccio", "Testaccio", 41.8785, 12.4825)
            val marmorata = s("marmorata-galvani", "Marmorata/Galvani", 41.8787, 12.4780)
            val fao = s("fao", "Aventino/FAO", 41.8790, 12.4795)
            val portaPortese = s("porta-portese", "Porta Portese", 41.8790, 12.4725)
            val trastevere = s("trastevere-pascarella", "Trastevere/Pascarella", 41.8908, 12.4772)

            line(
                id = "metro-a", code = "A", name = "Metro A", mode = TransitMode.METRO,
                headwaySeconds = 300, offsetSeconds = 40,
                speedKmh = 34.0, dwellSeconds = 25,
                outbound = listOf(
                    s("a-battistini", "Battistini", 41.9062, 12.4148),
                    s("a-cornelia", "Cornelia", 41.9065, 12.4248),
                    s("a-baldo-ubaldi", "Baldo degli Ubaldi", 41.9025, 12.4327),
                    s("a-valle-aurelia", "Valle Aurelia", 41.9046, 12.4418),
                    s("a-cipro", "Cipro", 41.9074, 12.4478),
                    s("a-ottaviano", "Ottaviano", 41.9114, 12.4583),
                    s("a-lepanto", "Lepanto", 41.9126, 12.4661),
                    s("a-flaminio", "Flaminio", 41.9140, 12.4745),
                    s("a-spagna", "Spagna", 41.9067, 12.4851),
                    s("a-barberini", "Barberini", 41.9039, 12.4882),
                    repubblica,
                    termini,
                    s("a-vittorio", "Vittorio Emanuele", 41.8946, 12.5078),
                    manzoni,
                    sanGiovanni,
                    reDiRoma,
                    ponteLungo,
                    furioCamillo,
                    colliAlbani,
                    arcoTravertino,
                    s("a-porta-furba", "Porta Furba", 41.8626, 12.5428),
                    s("a-numidio", "Numidio Quadrato", 41.8603, 12.5496),
                    s("a-lucio-sestio", "Lucio Sestio", 41.8582, 12.5536),
                    s("a-giulio-agricola", "Giulio Agricola", 41.8567, 12.5590),
                    s("a-subaugusta", "Subaugusta", 41.8544, 12.5665),
                    s("a-cinecitta", "Cinecittà", 41.8527, 12.5717),
                    s("a-anagnina", "Anagnina", 41.8426, 12.5865),
                ),
            )

            // ---------------------------------------------------------------- Metro B
            line(
                id = "metro-b", code = "B", name = "Metro B", mode = TransitMode.METRO,
                headwaySeconds = 360, offsetSeconds = 95,
                speedKmh = 32.0, dwellSeconds = 25,
                outbound = listOf(
                    s("b-laurentina", "Laurentina", 41.8265, 12.4813),
                    eurFermi,
                    eurPalasport,
                    eurMagliana,
                    marconi,
                    basilicaSanPaolo,
                    garbatella,
                    piramide,
                    circoMassimo,
                    colosseo,
                    s("b-cavour", "Cavour", 41.8946, 12.4935),
                    termini,
                    castroPretorio,
                    policlinico,
                    bologna,
                    tiburtina,
                    s("b-quintiliani", "Quintiliani", 41.9152, 12.5370),
                    montiTiburtini,
                    s("b-pietralata", "Pietralata", 41.9148, 12.5568),
                    s("b-santa-maria", "Santa Maria del Soccorso", 41.9153, 12.5668),
                    s("b-ponte-mammolo", "Ponte Mammolo", 41.9146, 12.5778),
                    s("b-rebibbia", "Rebibbia", 41.9137, 12.5915),
                ),
            )

            // ---------------------------------------------------------------- Metro B1
            line(
                id = "metro-b1", code = "B1", name = "Metro B1", mode = TransitMode.METRO,
                headwaySeconds = 540, offsetSeconds = 30,
                speedKmh = 30.0, dwellSeconds = 22,
                outbound = listOf(
                    bologna,
                    s("b1-sant-agnese", "Sant'Agnese/Annibaliano", 41.9240, 12.5215),
                    s("b1-libia", "Libia", 41.9295, 12.5240),
                    s("b1-conca-d-oro", "Conca d'Oro", 41.9365, 12.5295),
                    s("b1-jonio", "Jonio", 41.9465, 12.5303),
                ),
            )

            // ---------------------------------------------------------------- Metro C
            line(
                id = "metro-c", code = "C", name = "Metro C", mode = TransitMode.METRO,
                headwaySeconds = 480, offsetSeconds = 150,
                speedKmh = 33.0, dwellSeconds = 24,
                outbound = listOf(
                    sanGiovanni,
                    s("c-lodi", "Lodi", 41.8868, 12.5172),
                    s("c-pigneto", "Pigneto", 41.8868, 12.5285),
                    s("c-malatesta", "Malatesta", 41.8867, 12.5402),
                    s("c-teano", "Teano", 41.8855, 12.5494),
                    s("c-gardenie", "Gardenie", 41.8853, 12.5590),
                    s("c-mirti", "Mirti", 41.8856, 12.5681),
                    s("c-centocelle", "Parco di Centocelle", 41.8866, 12.5775),
                    s("c-alessandrino", "Alessandrino", 41.8838, 12.5868),
                    s("c-torre-spaccata", "Torre Spaccata", 41.8805, 12.5948),
                    s("c-torre-maura", "Torre Maura", 41.8785, 12.6022),
                    s("c-giardinetti", "Giardinetti", 41.8735, 12.6083),
                    s("c-torrenova", "Torrenova", 41.8650, 12.6125),
                    s("c-torre-angela", "Torre Angela", 41.8608, 12.6255),
                    s("c-torre-gaia", "Torre Gaia", 41.8598, 12.6382),
                    s("c-grotte-celoni", "Grotte Celoni", 41.8615, 12.6488),
                    s("c-due-leoni", "Due Leoni/Fontana Candida", 41.8608, 12.6592),
                    s("c-borghesiana", "Borghesiana", 41.8637, 12.6685),
                    s("c-bolognetta", "Bolognetta", 41.8657, 12.6768),
                    s("c-finocchio", "Finocchio", 41.8673, 12.6858),
                    s("c-graniti", "Graniti", 41.8652, 12.6962),
                    s("c-pantano", "Monte Compatri/Pantano", 41.8656, 12.7050),
                ),
            )

            // ---------------------------------------------------------------- Tram 8
            line(
                id = "tram-8", code = "8", name = "Tram 8", mode = TransitMode.TRAM,
                headwaySeconds = 480, offsetSeconds = 70,
                speedKmh = 14.0, dwellSeconds = 18,
                outbound = listOf(
                    s("t8-casaletto", "Casaletto", 41.8687, 12.4485),
                    s("t8-san-giovanni-dio", "S. Giovanni di Dio", 41.8708, 12.4535),
                    s("t8-san-camillo", "Gianicolense/S. Camillo", 41.8733, 12.4590),
                    s("t8-trastevere-fs", "Stazione Trastevere", 41.8728, 12.4662),
                    portaPortese,
                    s("t8-induno", "Induno", 41.8830, 12.4740),
                    s("t8-belli", "Belli", 41.8875, 12.4760),
                    trastevere,
                    venezia,
                ),
            )

            // ---------------------------------------------------------------- Bus 64
            line(
                id = "bus-64", code = "64", name = "Bus 64", mode = TransitMode.BUS,
                headwaySeconds = 600, offsetSeconds = 45,
                speedKmh = 15.0, dwellSeconds = 18,
                outbound = listOf(
                    termini, repubblica, nazionale, argentina, venezia, chiesaNuova, cavalleggeri, sanPietro,
                ),
            )

            // ---------------------------------------------------------------- Bus 40
            line(
                id = "bus-40", code = "40", name = "Bus 40", mode = TransitMode.BUS,
                headwaySeconds = 720, offsetSeconds = 210,
                speedKmh = 16.0, dwellSeconds = 18,
                outbound = listOf(
                    termini, repubblica, nazionale, venezia,
                    s("largo-augusto", "L.go Augusto", 41.9020, 12.4710),
                    s("castel-sant-angelo", "Castel Sant'Angelo", 41.9035, 12.4663),
                    cavalleggeri, sanPietro,
                ),
            )

            // ---------------------------------------------------------------- Bus 170
            line(
                id = "bus-170", code = "170", name = "Bus 170", mode = TransitMode.BUS,
                headwaySeconds = 600, offsetSeconds = 330,
                speedKmh = 17.0, dwellSeconds = 18,
                outbound = listOf(
                    termini, nazionale, venezia, argentina, colosseo, circoMassimo, fao, marmorata, ostiense,
                    basilicaSanPaolo, marconi, eurMagliana, eurPalasport, eurFermi,
                ),
            )

            // ---------------------------------------------------------------- Bus 23
            line(
                id = "bus-23", code = "23", name = "Bus 23", mode = TransitMode.BUS,
                headwaySeconds = 900, offsetSeconds = 120,
                speedKmh = 15.0, dwellSeconds = 18,
                outbound = listOf(
                    sanPietro, cavalleggeri,
                    s("lungotevere-sassia", "Lungotevere in Sassia", 41.9005, 12.4630),
                    trastevere, portaPortese, marmorata, testaccio, ostiense, garbatella, basilicaSanPaolo,
                ),
            )

            // ---------------------------------------------------------------- Bus 44
            line(
                id = "bus-44", code = "44", name = "Bus 44", mode = TransitMode.BUS,
                headwaySeconds = 720, offsetSeconds = 265,
                speedKmh = 15.0, dwellSeconds = 18,
                outbound = listOf(
                    termini, castroPretorio, policlinico, bologna, tiburtina,
                    s("b-quintiliani", "Quintiliani", 41.9152, 12.5370), montiTiburtini,
                ),
            )

            // ---------------------------------------------------------------- Bus 75
            line(
                id = "bus-75", code = "75", name = "Bus 75", mode = TransitMode.BUS,
                headwaySeconds = 780, offsetSeconds = 520,
                speedKmh = 15.0, dwellSeconds = 18,
                outbound = listOf(
                    termini, nazionale, colosseo, circoMassimo, fao, marmorata, testaccio, ostiense,
                    garbatella, basilicaSanPaolo,
                ),
            )
        }

        val lines = b.lineDrafts.toList()
        val stops = b.stopDrafts.values.map { TransitStop(it.id, it.name, it.position, it.lineIds.toList()) }
        Triple(lines, stops, lines.associateBy { it.id })
    }

    override val lines: List<TransitLine> get() = built.first
    override val stops: List<TransitStop> get() = built.second
    override val linesById: Map<String, TransitLine> get() = built.third
    override val stopsById: Map<String, TransitStop> by lazy { stops.associateBy { it.id } }

    override val landmarks: List<Place> = listOf(
        Place("lm-venezia", "Piazza Venezia", "Centro storico · posizione demo", LatLng(41.8956, 12.4822), PlaceKind.LANDMARK),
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

    override val stopPlaces: List<Place> by lazy {
        stops.map { stop ->
            val codes = stop.lineIds.mapNotNull { linesById[it]?.code }.joinToString(" · ")
            Place("stop:${stop.id}", stop.name, "$codes · Fermata", stop.position, PlaceKind.STOP, stop.id)
        }
    }

    override val allPlaces: List<Place> by lazy { landmarks + stopPlaces }

    private val normalizedPlaces = allPlaces.associateWith { normalize(it.name) to normalize(it.subtitle) }

    override fun searchPlaces(query: String, limit: Int): List<Place> {
        val q = normalize(query).trim()
        if (q.isBlank()) return (landmarks + stopPlaces).take(limit)
        return allPlaces.asSequence()
            .map { place ->
                val (name, subtitle) = normalizedPlaces.getValue(place)
                val nameScore = score(name, q)
                val score = if (nameScore > 0) nameScore else subtitleScore(subtitle, q)
                place to score
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Place, Int>> { it.second }.thenBy { it.first.kind.ordinal }.thenBy { it.first.name })
            .take(limit)
            .map { it.first }
            .toList()
    }

    /** Matches line codes in the subtitle, e.g. "64" finds the stops served by bus 64. */
    private fun subtitleScore(subtitle: String, query: String): Int {
        val tokens = query.split(' ').filter { it.length >= 2 }
        if (tokens.isEmpty()) return 0
        val words = subtitle.split(' ')
        return if (tokens.all { it in words }) 20 else 0
    }

    override fun defaultPlace(id: String): Place? = allPlaces.firstOrNull { it.id == id }

    private fun normalize(value: String): String =
        value.lowercase().replace('à', 'a').replace('è', 'e').replace('é', 'e').replace('ì', 'i')
            .replace('ò', 'o').replace('ù', 'u').replace("'", " ").replace("-", " ").replace("/", " ")

    private fun score(name: String, query: String): Int {
        val tokens = query.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return 0
        if (!tokens.all { name.contains(it) }) return 0
        return when {
            name == query -> 100
            name.startsWith(query) -> 80
            else -> 50 - name.indexOf(tokens.first()).coerceAtMost(20)
        }
    }
}
