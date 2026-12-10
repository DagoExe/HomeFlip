package com.homefilp.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import android.util.Log
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Misura l'impaginazione ([LockLayout]) su uno screenshot della schermata di blocco vera.
 *
 * - Testo: i pixel che si discostano dallo sfondo pulito. Le righe con testo formano le fasce
 *   dell'orologio (una o due) e della data, sopra o sotto; in una fascia dell'orologio ogni
 *   carattere è una colonna separata.
 * - Orologio: una riga ("16:45") o due (ore sopra i minuti). Si conosce l'ora mostrata, quindi si
 *   confrontano le misure con i glifi di ogni carattere degli orologi di One UI ([ClockFonts]) e si
 *   tiene quello che coincide. Dimensione e peso vengono dai bordi sinistro e destro dei caratteri (la
 *   larghezza dei glifi cresce col peso più degli avanzamenti); la cima delle cifre dà la linea di
 *   base, il fondo di ogni cifra il suo `HEGT` (il glifo si allunga verso il basso, in modo lineare).
 * - Data: intera ("mar 8 dicembre") o col mese abbreviato ("mar 8 dic"), forse seguita dal meteo.
 *   La dimensione dall'altezza dice dove finirebbe ciascuna forma; quella giusta finisce lì, seguita
 *   da niente o da uno spazio e dal meteo. Poi dimensione dalla larghezza, posizione dal primo pixel.
 * - Widget: la fascia sotto l'orologio; se non c'è, lo stile del blocco non ha widget.
 * - Allineamento: orologio e data centrati sullo schermo o a sinistra.
 * - Barra di stato chiara o scura: la pillola della batteria più chiara o più scura dello sfondo.
 * - Sfondo di widget e cerchio della fotocamera: fit lineare per canale tra lo screenshot e lo
 *   sfondo sfocato ([CoverWallpaper.blurSmall]), sui pixel senza icone.
 */
internal object LockLayoutSampler {
    private const val TAG = "HomeFilp/Lock"
    private const val TEXT_DIFF = 60

    /** Zona in cui cercare data e orologio: sotto la barra di stato, a sinistra della fotocamera. */
    private const val AREA_X0 = 30
    private const val AREA_X1 = 720
    private const val AREA_Y0 = 70
    private const val AREA_Y1 = 760

    /** Distanza tra il fondo della cifra più lunga e il bordo alto dei widget (con i due sfondi provati). */
    private const val WIDGET_GAP = 41f
    /** Spazio minimo tra il testo della data e il meteo, in em (tra le lettere è ~0,1 em). */
    private const val DATE_WEATHER_MIN_GAP_EM = 0.3f
    /** Scarto massimo tra la fine prevista e quella misurata della data, in frazione della larghezza. */
    private const val DATE_MAX_ERROR = 0.06f
    /** Scarto massimo tra il centro del testo e quello dello schermo per considerarlo centrato. */
    private const val CENTER_TOLERANCE = 8f
    private val WIDGET_X = intArrayOf(66, 236)
    private const val WIDGET_SIDE = 140
    private const val WIDGET_CORNER = 38
    private const val CAMERA_X = 832f
    private const val CAMERA_Y = 755f

    /** Tono atteso quando lo sfondo sotto il riquadro è quasi uniforme e il fit non basta. */
    private const val PRIOR_GAIN = 0.75f
    private const val MAX_TONE_ERROR = 12.0

    class Result(
        val layout: LockLayout,
        /** Riquadri del testo, per leggerne i colori: x0, y0, x1, y1 (esclusi). */
        val clockBox: IntArray,
        val dateBox: IntArray,
        /**
         * Colore previsto del fondo dei widget nel punto (x, y), senza icone: sfondo sfocato con il
         * tono misurato. Null se il tono non è stato misurato.
         */
        val widgetBackground: ((Int, Int) -> Int)?,
    )

    private class Box(var x0: Int, var y0: Int, var x1: Int, var y1: Int, var pixels: Int = 0)

    fun analyze(
        context: android.content.Context,
        shot: Bitmap,
        wallpaper: Bitmap,
        blurred: Bitmap?,
        time: String,
        now: java.time.LocalDateTime,
        faces: LockTypefaces,
        fonts: List<ClockFont>,
    ): Result? {
        val w = shot.width
        val h = shot.height
        if (w != wallpaper.width || h != wallpaper.height || w < AREA_X1 || h < AREA_Y1) return null
        if (fonts.isEmpty()) return null
        val dateFace = faces.date ?: return null

        val shotPx = IntArray(w * h).also { shot.getPixels(it, 0, w, 0, 0, w, h) }
        val wallPx = IntArray(w * h).also { wallpaper.getPixels(it, 0, w, 0, 0, w, h) }
        fun text(x: Int, y: Int) = diff(shotPx[y * w + x], wallPx[y * w + x]) > TEXT_DIFF
        /** Testo fuori dal cerchio della fotocamera, in basso a destra. */
        fun ink(x: Int, y: Int) = !(x >= CAMERA_ZONE_X && y >= CAMERA_ZONE_Y) && text(x, y)

        // Fasce di righe con testo.
        val bands = ArrayList<IntArray>()
        var start = -1
        var lastText = -100
        for (y in AREA_Y0 until AREA_Y1) {
            var n = 0
            for (x in AREA_X0 until AREA_X1) if (text(x, y)) n++
            if (n >= 2) {
                if (start < 0 || y - lastText > 4) {
                    if (start >= 0) bands += intArrayOf(start, lastText + 1)
                    start = y
                }
                lastText = y
            }
        }
        if (start >= 0) bands += intArrayOf(start, lastText + 1)
        val bandsText = bands.joinToString { "${it[0]}–${it[1]}" }
        // Orologio: la prima fascia alta, più la successiva se è alta anche lei e vicina (ore sopra
        // i minuti). Data: la fascia bassa più vicina all'orologio, sopra o sotto.
        val tall = bands.filter { it[1] - it[0] >= 80 }
        val first = tall.firstOrNull() ?: return fail("orologio non trovato (fasce $bandsText)")
        val second = tall.getOrNull(1)?.takeIf { it[0] - first[1] <= MAX_LINE_GAP }
        val clockBands = listOfNotNull(first, second)
        val clockTopY = first[0]
        val clockBandBottom = clockBands.last()[1]
        val dateBand = bands
            .filter { it[1] - it[0] in 15..90 }
            .mapNotNull { band ->
                val distance = if (band[1] <= clockTopY) clockTopY - band[1] else band[0] - clockBandBottom
                if (distance in 0..MAX_DATE_DISTANCE) band to distance else null
            }
            .minByOrNull { it.second }?.first
            ?: return fail("data non trovata (fasce $bandsText)")
        val texts = if (second == null) listOf(time) else listOf(time.substringBefore(':'), time.substringAfter(':'))
        val allText = texts.joinToString("")

        // Riquadro di ogni riga dell'orologio, su tutta la larghezza (gli orologi grandi superano
        // AREA_X1) ma senza il cerchio della fotocamera.
        val lineBoxes = clockBands.map { band ->
            val box = Box(w, band[1], 0, band[0])
            for (y in band[0] until band[1]) for (x in 0 until w) if (ink(x, y)) {
                box.x0 = minOf(box.x0, x); box.x1 = maxOf(box.x1, x + 1)
                box.y0 = minOf(box.y0, y); box.y1 = maxOf(box.y1, y + 1)
                box.pixels++
            }
            box
        }
        if (lineBoxes.any { it.x1 <= it.x0 }) return fail("orologio vuoto")

        // Caratteri di ogni riga: colonne con testo separate da colonne vuote. Se ne escono più dei
        // caratteri (un carattere disegnato a tratti), si uniscono i pezzi più vicini. Con i
        // caratteri fatti di pezzi staccati (a strisce) può non riuscire: allora null, e si misura
        // la riga intera.
        val lines: List<List<Box>>? = clockBands.mapIndexed { li, band ->
            val runs = ArrayList<Box>()
            var current: Box? = null
            for (x in lineBoxes[li].x0 until lineBoxes[li].x1) {
                var top = -1
                var bottom = -1
                var n = 0
                for (y in band[0] until band[1]) if (ink(x, y)) {
                    if (top < 0) top = y
                    bottom = y
                    n++
                }
                val box = current
                if (n == 0) { current = null; continue }
                if (box == null) {
                    current = Box(x, top, x + 1, bottom + 1, n).also { runs += it }
                } else {
                    box.x1 = x + 1
                    box.y0 = minOf(box.y0, top)
                    box.y1 = maxOf(box.y1, bottom + 1)
                    box.pixels += n
                }
            }
            val glyphs = runs.filter { it.pixels >= 40 }.toMutableList()
            while (glyphs.size > texts[li].length) {
                val i = (0 until glyphs.size - 1).minByOrNull { glyphs[it + 1].x0 - glyphs[it].x1 }!!
                val a = glyphs[i]
                val b = glyphs.removeAt(i + 1)
                a.x1 = b.x1; a.y0 = minOf(a.y0, b.y0); a.y1 = maxOf(a.y1, b.y1); a.pixels += b.pixels
            }
            if (glyphs.size != texts[li].length) null else glyphs
        }.takeIf { l -> l.all { it != null } }?.map { it!! }
        if (allText.none { it.isDigit() }) return fail("nessuna cifra in \"$time\"")

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = UNITS }
        // Contorno vero del glifo: getTextBounds arrotonda ai pixel interi e qui sbaglia il margine sinistro.
        val path = Path()
        fun use(font: ClockFont, weight: Float?, hegt: Float) {
            // Azzerare prima: il Paint non riapplica una stringa di variazioni uguale alla precedente.
            paint.fontVariationSettings = null
            paint.typeface = font.typeface
            val variation = font.variation(weight, hegt) ?: return
            // Il Typeface con le variazioni si crea una volta sola: la ricerca del peso prova sempre gli
            // stessi valori, a ogni tentativo e a ogni accensione.
            val key = font.key + '|' + variation
            val varied = variedFaces.get(key) ?: run {
                paint.fontVariationSettings = variation
                paint.typeface.also { variedFaces.put(key, it) }
            }
            paint.typeface = varied
        }
        fun bounds(line: String, index: Int): RectF {
            path.reset()
            paint.getTextPath(line, index, index + 1, 0f, 0f, path)
            return RectF().also { path.computeBounds(it, true) }
        }

        // 1) Quale carattere: ogni riga disegnata col carattere candidato, allargata alla larghezza
        //    misurata e allineata in alto, deve coprire gli stessi pixel dello scatto (intersezione
        //    su unione, a 1/4 della risoluzione). Si confronta solo la parte alta delle cifre: con lo
        //    Stretch il fondo si allunga.
        val cells = lineBoxes.map { box -> MaskGrid(box, ::ink) }
        val render = MaskRenderer()
        fun maskAt(font: ClockFont, weight: Float?): Fit? {
            use(font, weight, 1f)
            var inter = 0
            var union = 0
            val xs = FloatArray(texts.size)
            val baselines = FloatArray(texts.size)
            var k = 0f
            for ((li, line) in texts.withIndex()) {
                path.reset()
                paint.getTextPath(line, 0, line.length, 0f, 0f, path)
                val rb = RectF().also { path.computeBounds(it, true) }
                if (rb.isEmpty) return null
                val box = lineBoxes[li]
                val kl = (box.x1 - box.x0 - 1) / rb.width()
                if (kl * UNITS !in 60f..420f) return null
                k += kl / texts.size
                xs[li] = box.x0 + 0.5f - kl * rb.left
                baselines[li] = box.y0 + 0.5f - kl * rb.top
                val rows = minOf(cells[li].rows, ((rb.height() * kl * TOP_PART) / MaskGrid.CELL).toInt().coerceAtLeast(1))
                val counts = render.compare(path, kl, xs[li] - box.x0, baselines[li] - box.y0, cells[li], rows)
                inter += counts.first
                union += counts.second
            }
            if (union == 0) return null
            return Fit(font, weight, xs, baselines, k, 1f - inter.toFloat() / union)
        }
        fun bestMask(font: ClockFont, fine: Boolean): Fit? {
            val range = font.weightRange ?: return maskAt(font, null)
            val span = range.endInclusive - range.start
            val coarse = maxOf(10f, span / 8f)
            var best: Fit? = null
            fun tryW(w: Float) { maskAt(font, w.coerceIn(range))?.let { if (best == null || it.error < best!!.error) best = it } }
            var w = range.start
            while (w <= range.endInclusive + 0.01f) { tryW(w); w += coarse }
            if (fine) {
                val c = best?.weight ?: return best
                var f = c - coarse
                while (f <= c + coarse) { tryW(f); f += coarse / 8f }
            }
            return best
        }

        // 2) Misure precise, se i caratteri si separano: i bordi sinistro e destro di ogni carattere
        //    devono cadere dove li mette il carattere (avanzamenti, nessuna spaziatura in più), e la
        //    cima e il fondo delle cifre sulla stessa linea di base. Scala comune, origine per riga,
        //    minimi quadrati.
        fun fitAt(font: ClockFont, weight: Float?): Fit? {
            val glyphLines = lines ?: return null
            use(font, weight, 1f)
            class Edge(val u: Float, val v: Float)
            val edges = texts.mapIndexed { li, line ->
                val out = ArrayList<Edge>()
                var cursor = 0f
                for (i in line.indices) {
                    val b = bounds(line, i)
                    if (b.isEmpty) return null
                    // Il primo e l'ultimo pixel accesi sono mezzi coperti dall'antialiasing.
                    out += Edge(cursor + b.left, glyphLines[li][i].x0 + 0.5f)
                    out += Edge(cursor + b.right, glyphLines[li][i].x1 - 0.5f)
                    cursor += paint.measureText(line, i, i + 1)
                }
                out
            }
            var cov = 0.0
            var varU = 0.0
            for (e in edges) {
                val mu = e.map { it.u }.average()
                val mv = e.map { it.v }.average()
                for (p in e) { cov += (p.u - mu) * (p.v - mv); varU += (p.u - mu) * (p.u - mu) }
            }
            if (varU == 0.0) return null
            val k = (cov / varU).toFloat()
            if (k * UNITS !in 60f..420f) return null
            var err = 0.0
            var n = 0
            val xs = FloatArray(texts.size)
            val baselines = FloatArray(texts.size)
            for ((li, e) in edges.withIndex()) {
                val x = (e.map { it.v }.average() - k * e.map { it.u }.average()).toFloat()
                xs[li] = x
                for (p in e) { err += abs(x + k * p.u - p.v); n++ }
                val line = texts[li]
                val digits = line.indices.filter { line[it].isDigit() }
                val tops = digits.map { i -> glyphLines[li][i].y0 + 0.5f - k * bounds(line, i).top }.sorted()
                if (tops.isEmpty()) return null
                val base = tops[tops.size / 2]
                baselines[li] = base
                for (i in digits) {
                    val b = bounds(line, i)
                    err += abs(base + k * b.top - (glyphLines[li][i].y0 + 0.5f)); n++
                    // Con l'allungamento il fondo si sposta: lo si misura dopo.
                    if (!font.hasHeight) { err += abs(base + k * b.bottom - (glyphLines[li][i].y1 - 0.5f)); n++ }
                }
            }
            return Fit(font, weight, xs, baselines, k, (err / n).toFloat())
        }
        fun bestWeight(font: ClockFont): Fit? {
            val range = font.weightRange ?: return fitAt(font, null)
            val span = range.endInclusive - range.start
            val coarse = maxOf(10f, span / 14f)
            var best: Fit? = null
            fun tryW(w: Float) { fitAt(font, w.coerceIn(range))?.let { if (best == null || it.error < best!!.error) best = it } }
            var w = range.start
            while (w <= range.endInclusive + 0.01f) { tryW(w); w += coarse }
            val c = best?.weight ?: return best
            var f = c - coarse
            while (f <= c + coarse) { tryW(f); f += 1f }
            return best
        }

        // Prima il carattere dell'ultima lettura: se torna, niente ricerca tra tutti.
        val previous = fonts.firstOrNull { it.key == lastFont }
        var font: ClockFont? = previous?.takeIf { p ->
            bestWeight(p)?.let { it.error <= GOOD_FIT } ?: ((bestMask(p, fine = false)?.error ?: 1f) <= GOOD_MASK)
        }
        if (font == null) {
            val ranked = fonts.mapNotNull { bestMask(it, fine = false) }.sortedBy { it.error }
            Log.i(TAG, "Carattere dell'orologio: " +
                ranked.take(3).joinToString { "%s %.0f%%".format(it.font.name, (1 - it.error) * 100) })
            // Le varianti degli altri caratteri provati non servono più: ~300, ~20 KB nativi l'una.
            val keep = ranked.firstOrNull()?.font?.key + '|'
            variedFaces.snapshot().keys.filterNot { it.startsWith(keep) }.forEach { variedFaces.remove(it) }
            val top = ranked.firstOrNull() ?: return fail("orologio non misurabile")
            if (top.error > MAX_MASK_ERROR) {
                return fail("nessun carattere coincide (il migliore, %s, al %.0f%%)".format(top.font.name, (1 - top.error) * 100))
            }
            font = top.font
        }
        val edgeFit = bestWeight(font)?.takeIf { it.error <= MAX_FIT_ERROR }
        val fit = edgeFit ?: bestMask(font, fine = true) ?: return fail("orologio non misurabile")
        lastFont = font.key
        val weight = fit.weight
        val k = fit.k
        val size = k * UNITS
        val clockX = fit.xs[0]
        val baseline = fit.baselines[0]

        // Allungamento per cifra, solo se i caratteri si separano.
        val glyphLines = lines
        val hegt = if (!font.hasHeight || edgeFit == null || glyphLines == null) emptyList() else texts.flatMapIndexed { li, line ->
            line.indices.map { i ->
                use(font, weight, 1f)
                val b1 = bounds(line, i).bottom
                use(font, weight, 1000f)
                val b1000 = bounds(line, i).bottom
                val bottom = (glyphLines[li][i].y1 - 0.5f - fit.baselines[li]) / k
                if (b1000 == b1) 1f else (1f + (bottom - b1) / (b1000 - b1) * 999f).coerceIn(1f, 1000f)
            }
        }
        // Data: riquadro di tutta la riga e colonne con testo.
        val dateBox = Box(AREA_X1, dateBand[1], AREA_X0, dateBand[0])
        val dateInk = BooleanArray(w + 1)
        for (y in dateBand[0] until dateBand[1]) for (xx in 0 until w) if (ink(xx, y)) {
            dateBox.x0 = minOf(dateBox.x0, xx); dateBox.x1 = maxOf(dateBox.x1, xx + 1)
            dateBox.y0 = minOf(dateBox.y0, y); dateBox.y1 = maxOf(dateBox.y1, y + 1)
            dateInk[xx] = true
        }
        paint.fontVariationSettings = null
        paint.typeface = dateFace
        fun dateBounds(text: String): RectF {
            path.reset()
            paint.getTextPath(text, 0, text.length, 0f, 0f, path)
            return RectF().also { path.computeBounds(it, true) }
        }
        // Forma della data: per ognuna, la dimensione dall'altezza della riga dice dove finirebbe il
        // testo; la forma giusta finisce su una colonna vuota seguita da niente o da uno spazio.
        class DateFit(val short: Boolean, val text: String, val end: Int, val weather: Boolean, val error: Float)
        var dateFit: DateFit? = null
        for (short in listOf(false, true)) {
            val candidate = LockLayout.dateText(now, short)
            val b = dateBounds(candidate)
            if (b.height() <= 0f || b.width() <= 0f) continue
            val sizeFromHeight = (dateBox.y1 - dateBox.y0 - 1) / b.height() * UNITS
            val predicted = dateBox.x0 + 0.5f + b.width() * sizeFromHeight / UNITS
            var end = -1
            for (x in dateBox.x0 until dateBox.x1) if (dateInk[x] && !dateInk[x + 1]) {
                if (end < 0 || abs(x + 0.5f - predicted) < abs(end + 0.5f - predicted)) end = x
            }
            if (end < 0) continue
            val error = abs(end + 0.5f - predicted) / (predicted - dateBox.x0)
            val next = (end + 1 until dateBox.x1).firstOrNull { dateInk[it] }
            val spaced = next == null || next - end - 1 >= DATE_WEATHER_MIN_GAP_EM * sizeFromHeight
            if (error > DATE_MAX_ERROR || !spaced) continue
            if (dateFit == null || error < dateFit.error) dateFit = DateFit(short, candidate, end, next != null, error)
        }
        val date = dateFit ?: DateFit(false, LockLayout.dateText(now), dateBox.x1 - 1, false, 1f).also {
            Log.i(TAG, "Forma della data non riconosciuta: uso la data intera")
        }
        val db = dateBounds(date.text)
        val dateSize = (date.end - dateBox.x0) / db.width() * UNITS
        if (dateSize !in 25f..80f) return fail("dimensione della data fuori scala (%.1f)".format(dateSize))
        val dk = dateSize / UNITS
        // La cima del solo testo: l'icona del meteo potrebbe essere più alta.
        var textTop = dateBox.y1
        for (y in dateBox.y0 until dateBox.y1) if ((dateBox.x0..date.end).any { text(it, y) }) { textTop = y; break }
        val dateBaseline = textTop + 0.5f - dk * db.top
        val dateX = dateBox.x0 + 0.5f - dk * db.left

        // Icona del meteo: nel riquadro in cui la disegna la replica (dopo l'avanzamento dell'ultimo
        // carattere, misure in WeatherIcons), quale delle icone vere coincide con lo scatto.
        val weatherIcon = if (!date.weather) null else {
            var advance = 0f
            for (i in date.text.indices) advance += paint.measureText(date.text, i, i + 1)
            val side = WeatherIcons.ICON_EM * dateSize
            val left = dateX + advance * dk + WeatherIcons.GAP_EM * dateSize
            val top = dateBaseline - WeatherIcons.RISE_EM * dateSize - side / 2
            val t0 = System.nanoTime()
            WeatherIcons.recognize(context, left, top, side) { x, y -> x in 0 until w && y in 0 until h && text(x, y) }
                .also {
                    Log.i(TAG, "Icona del meteo: " + (it?.let { (n, s) -> "%s (%.0f%%)".format(n, s * 100) } ?: "non riconosciuta") +
                        ", %.1f ms".format((System.nanoTime() - t0) / 1e6))
                }
                ?.first
        }

        // Allineamento: centrati se orologio e data hanno il centro su quello dello schermo.
        val dateCenter = (dateBox.x0 + dateBox.x1) / 2f
        val centered = lineBoxes.all { l -> abs((l.x0 + l.x1) / 2f - w / 2f) <= CENTER_TOLERANCE } &&
            abs(dateCenter - w / 2f) <= CENTER_TOLERANCE

        // Barra di stato: la pillola della batteria (x 843–907, y 22–60) è più scura dello sfondo
        // solo con la barra scura, a qualunque livello di carica.
        var shotLum = 0L
        var wallLum = 0L
        for (y in 24 until 58) for (x in 850 until minOf(900, w)) {
            shotLum += luminance(shotPx[y * w + x])
            wallLum += luminance(wallPx[y * w + x])
        }
        val statusDark = shotLum < wallLum - 25L * 34 * 50

        // Widget: la fascia successiva all'orologio (la prima riga è mezza coperta dall'antialiasing).
        // (sotto l'elemento più in basso tra orologio e data).
        val clockBottom = maxOf(lineBoxes.maxOf { it.y1 }, dateBox.y1)
        val widgetBand = bands.firstOrNull { it[0] >= clockBottom + 15 && it[0] <= clockBottom + 80 && it[1] - it[0] >= 100 }
        val widgetY = widgetBand?.let { it[0] + 1f } ?: (clockBottom + WIDGET_GAP)

        val sampleBlur = blurred?.let { BlurSampler(it, w, h) }
        val widgetTone = sampleBlur?.takeIf { widgetBand != null }?.let { blur ->
            val points = ArrayList<IntArray>()
            val top = Math.round(widgetY)
            for (x0 in WIDGET_X) for (dy in 10 until WIDGET_SIDE - 10) for (dx in 10 until WIDGET_SIDE - 10) {
                // Solo la cornice: icone e testo stanno al centro, gli angoli sono arrotondati.
                if (dx in 25 until WIDGET_SIDE - 25 && dy in 15 until WIDGET_SIDE - 12) continue
                val corner = (dx < WIDGET_CORNER || dx >= WIDGET_SIDE - WIDGET_CORNER) &&
                    (dy < WIDGET_CORNER || dy >= WIDGET_SIDE - WIDGET_CORNER)
                if (corner) continue
                val px = x0 + dx
                val py = top + dy
                if (py >= h) continue
                points += intArrayOf(px, py)
            }
            fitTone(points, shotPx, w, blur, "widget")
        }
        val shortcutTone = sampleBlur?.let { blur ->
            val points = ArrayList<IntArray>()
            for (py in (CAMERA_Y - 54).toInt()..(CAMERA_Y + 54).toInt()) for (px in (CAMERA_X - 54).toInt()..(CAMERA_X + 54).toInt()) {
                val r = hypot(px - CAMERA_X, py - CAMERA_Y)
                if (r in 44f..53f && px in 0 until w && py in 0 until h) points += intArrayOf(px, py)
            }
            fitTone(points, shotPx, w, blur, "fotocamera")
        }

        val layout = LockLayout(
            clockSize = size,
            clockWeight = weight ?: 0f,
            clockX = clockX,
            clockBaseline = baseline,
            clockHegt = hegt,
            dateSize = dateSize,
            dateX = dateX,
            dateBaseline = dateBaseline,
            widgetY = widgetY,
            widgetTone = widgetTone ?: LockLayout.Default.widgetTone,
            shortcutTone = shortcutTone,
            widgets = widgetBand != null,
            dateShort = date.short,
            dateWeather = date.weather,
            weatherIcon = weatherIcon,
            centered = centered,
            statusDark = statusDark,
            clockFont = font.key,
            secondLine = if (texts.size == 2) LockLayout.Line(fit.xs[1], fit.baselines[1]) else null,
        )
        val clockBox = intArrayOf(
            (lineBoxes.minOf { it.x0 } - 4).coerceAtLeast(0), (lineBoxes.minOf { it.y0 } - 3).coerceAtLeast(0),
            (lineBoxes.maxOf { it.x1 } + 4).coerceAtMost(w), (lineBoxes.maxOf { it.y1 } + 3).coerceAtMost(h),
        )
        val dateRect = intArrayOf(
            (dateBox.x0 - 4).coerceAtLeast(0), (dateBox.y0 - 4).coerceAtLeast(0),
            (dateBox.x1 + 4).coerceAtMost(w), (dateBox.y1 + 4).coerceAtMost(h),
        )
        val fittedTone = widgetTone
        val background: ((Int, Int) -> Int)? = if (sampleBlur != null && fittedTone != null) {
            { px, py ->
                var argb = 0xFF shl 24
                for (c in 0..2) {
                    val v = (sampleBlur.channel(px, py, c) * fittedTone.gain[c] + fittedTone.offset[c]).toInt().coerceIn(0, 255)
                    argb = argb or (v shl (16 - 8 * c))
                }
                argb
            }
        } else null
        return Result(layout, clockBox, dateRect, background)
    }

    private const val UNITS = 1000f

    /** Scarto medio dei bordi dei caratteri sotto cui il carattere dell'ultima lettura va bene. */
    private const val GOOD_FIT = 1.5f
    private const val MAX_FIT_ERROR = 2.5f
    /** Confronto delle righe intere: 1 − intersezione/unione dei pixel di testo. */
    private const val GOOD_MASK = 0.15f
    private const val MAX_MASK_ERROR = 0.35f
    /** Parte alta delle cifre usata nel confronto (sotto, lo Stretch si allunga). */
    private const val TOP_PART = 0.6f
    /** Cerchio della fotocamera: fuori dalla ricerca del testo. */
    private const val CAMERA_ZONE_X = 760
    private const val CAMERA_ZONE_Y = 690

    /** Pixel di testo di una riga dell'orologio, a celle di [CELL]×[CELL] (testo se lo è almeno metà). */
    private class MaskGrid(val box: Box, ink: (Int, Int) -> Boolean) {
        val cols = (box.x1 - box.x0 + CELL - 1) / CELL
        val rows = (box.y1 - box.y0 + CELL - 1) / CELL
        val on = BooleanArray(cols * rows)

        init {
            for (r in 0 until rows) for (c in 0 until cols) {
                var n = 0
                var t = 0
                for (y in box.y0 + r * CELL until minOf(box.y1, box.y0 + (r + 1) * CELL)) {
                    for (x in box.x0 + c * CELL until minOf(box.x1, box.x0 + (c + 1) * CELL)) {
                        t++
                        if (ink(x, y)) n++
                    }
                }
                on[r * cols + c] = n * 2 >= t
            }
        }

        companion object {
            const val CELL = 4
        }
    }

    /** Disegna un contorno sulle celle di una [MaskGrid] e conta intersezione e unione. */
    private class MaskRenderer {
        private var bitmap: Bitmap? = null
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val matrix = android.graphics.Matrix()
        private val scaled = Path()

        /** [path] in unità del carattere; origine in ([ox], [oy]) rispetto all'angolo della riga. */
        fun compare(path: Path, k: Float, ox: Float, oy: Float, grid: MaskGrid, rows: Int): Pair<Int, Int> {
            val cw = grid.cols
            val ch = grid.rows
            var bmp = bitmap
            if (bmp == null || bmp.width < cw || bmp.height < ch) {
                bmp?.recycle()
                bmp = Bitmap.createBitmap(maxOf(cw, 256), maxOf(ch, 128), Bitmap.Config.ARGB_8888)
                bitmap = bmp
            }
            bmp!!.eraseColor(0)
            val cell = MaskGrid.CELL.toFloat()
            matrix.setScale(k / cell, k / cell)
            matrix.postTranslate(ox / cell, oy / cell)
            path.transform(matrix, scaled)
            android.graphics.Canvas(bmp).drawPath(scaled, fill)
            val px = IntArray(cw * ch)
            bmp.getPixels(px, 0, cw, 0, 0, cw, ch)
            var inter = 0
            var union = 0
            for (r in 0 until minOf(rows, ch)) for (c in 0 until cw) {
                val drawn = (px[r * cw + c] ushr 24) >= 128
                val seen = grid.on[r * cw + c]
                if (drawn && seen) inter++
                if (drawn || seen) union++
            }
            return inter to union
        }
    }
    /** Distanza massima tra le due righe dell'orologio e tra orologio e data. */
    private const val MAX_LINE_GAP = 120
    private const val MAX_DATE_DISTANCE = 200

    /** Il carattere dell'orologio trovato nell'ultima lettura. */
    @Volatile private var lastFont: String? = null

    /** Typeface con le variazioni già applicate, per carattere e stringa di variazioni (vedi `use`). */
    // ~20 KB nativi per voce. Dopo una ricerca tra tutti i caratteri restano solo quelle del carattere scelto.
    private val variedFaces = LruCache<String, Typeface>(1024)

    private class Fit(
        val font: ClockFont,
        val weight: Float?,
        val xs: FloatArray,
        val baselines: FloatArray,
        val k: Float,
        val error: Float,
    )

    private fun fail(reason: String): Result? {
        Log.i(TAG, "Impaginazione non letta: $reason")
        return null
    }

    private fun luminance(c: Int): Int = (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10

    private fun diff(a: Int, b: Int): Int =
        abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) +
            abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) +
            abs((a and 0xFF) - (b and 0xFF))

    /** Lo sfondo sfocato rimpicciolito, letto come se fosse ingrandito a [w]×[h] (bilineare). */
    private class BlurSampler(bitmap: Bitmap, private val w: Int, private val h: Int) {
        private val bw = bitmap.width
        private val bh = bitmap.height
        private val px = IntArray(bw * bh).also { bitmap.getPixels(it, 0, bw, 0, 0, bw, bh) }

        fun channel(x: Int, y: Int, c: Int): Float {
            val fx = ((x + 0.5f) * bw / w - 0.5f).coerceIn(0f, bw - 1f)
            val fy = ((y + 0.5f) * bh / h - 0.5f).coerceIn(0f, bh - 1f)
            val x0 = fx.toInt(); val y0 = fy.toInt()
            val x1 = minOf(x0 + 1, bw - 1); val y1 = minOf(y0 + 1, bh - 1)
            val tx = fx - x0; val ty = fy - y0
            val shift = 16 - 8 * c
            fun v(xx: Int, yy: Int) = ((px[yy * bw + xx] shr shift) and 0xFF).toFloat()
            val top = v(x0, y0) * (1 - tx) + v(x1, y0) * tx
            val bottom = v(x0, y1) * (1 - tx) + v(x1, y1) * tx
            return top * (1 - ty) + bottom * ty
        }
    }

    /**
     * Fit per canale `schermo = guadagno · sfocato + offset`, con una spinta verso [PRIOR_GAIN]
     * quando lo sfondo sotto è quasi uniforme (allora conta solo il colore medio).
     */
    private fun fitTone(points: List<IntArray>, shot: IntArray, w: Int, blur: BlurSampler, what: String): LockLayout.Tone? {
        if (points.size < 200) return null
        val n = points.size
        val gain = FloatArray(3)
        val offset = FloatArray(3)
        var err = 0.0
        for (c in 0..2) {
            val shift = 16 - 8 * c
            val ys = DoubleArray(n) { ((shot[points[it][1] * w + points[it][0]] shr shift) and 0xFF).toDouble() }
            val xs = DoubleArray(n) { blur.channel(points[it][0], points[it][1], c).toDouble() }
            val mx = xs.average()
            val my = ys.average()
            var cov = 0.0
            var varX = 0.0
            for (i in 0 until n) {
                cov += (xs[i] - mx) * (ys[i] - my)
                varX += (xs[i] - mx) * (xs[i] - mx)
            }
            // Equivale a 100 punti in più con uno scarto di 10 livelli e il guadagno atteso.
            val lambda = n * 100.0
            val g = ((cov + lambda * PRIOR_GAIN) / (varX + lambda)).coerceIn(0.0, 1.5)
            val o = my - g * mx
            gain[c] = g.toFloat()
            offset[c] = o.toFloat()
            for (i in 0 until n) err += abs(g * xs[i] + o - ys[i])
        }
        err /= n * 3
        val tone = LockLayout.Tone(gain, offset)
        Log.i(TAG, "Tono $what: $tone, scarto %.1f su $n pixel".format(err))
        return if (err <= MAX_TONE_ERROR) tone else null
    }
}
