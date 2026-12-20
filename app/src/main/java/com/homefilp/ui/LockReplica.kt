package com.homefilp.ui

import android.content.Context
import android.graphics.Typeface
import android.provider.Settings
import android.util.Log
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.homefilp.media.StatusIconRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.temporal.ChronoUnit
import com.homefilp.R
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.delay
import java.io.File
import java.time.LocalDateTime

/*
 * Replica della schermata di blocco della FlexWindow di One UI 9, com'è sul telefono
 * dell'utente. Tutte le misure sono in pixel dello schermo esterno (948×1048, 380 dpi),
 * prese da uno screenshot del blocco vero (7/12/2026), e convertite con la densità reale.
 */

private const val TAG = "HomeFilp/Lock"

// I colori di orologio, data e widget seguono lo sfondo: vedi LockColors.
/** Solo se lo sfondo non è leggibile: altrimenti i widget mostrano lo sfondo sfocato. */
private val WidgetBackground = Color(0xFF1B1D21).copy(alpha = 0.9f)
private val ShortcutBackground = Color(0xFF5B6068).copy(alpha = 0.92f)
// Sul blocco vero la pillola è semitrasparente: lo sfondo si intravede.
private val BatteryFull = Color.White.copy(alpha = 0.89f)
private val BatteryEmpty = Color.White.copy(alpha = 0.6f)
private val StatusIconTint = Color(0xFFE4E4E7)
private val BatteryText = Color(0xFF4D4D52)
/**
 * Batteria scarica (System UI, `status_bar_battery_critical_level`): parte carica rossa e piena
 * tra il 5% e il 15% senza carica, uguale con la barra chiara e con quella scura.
 */
private val BatteryCritical = Color(0xFFD93E36)
// Barra scura (sugli sfondi chiari), misurata sul blocco vero: icone e pillola #2E2D33, la parte
// scarica della pillola allo stesso colore al 50%, cifre chiare.
private val DarkStatusInk = Color(0xFF2E2D33)
private val DarkBatteryEmpty = DarkStatusInk.copy(alpha = 0.5f)
private val DarkBatteryText = Color(0xFFE9E9EC)
/** Lucchetto con la barra scura: più scuro delle altre icone (misurato #0C0C0E). */
private val PadlockDark = Color(0xFF0E0E10)

/** Converte pixel dello schermo esterno in dp. */
@Composable
internal fun Float.px(): Dp = with(LocalDensity.current) { this@px.toDp() }

/** Converte pixel dello schermo esterno in sp (indipendente dalla dimensione del testo di sistema). */
@Composable
internal fun Float.pxSp(): TextUnit = with(LocalDensity.current) { this@pxSp.toSp() }

/** Testo senza margini extra sopra e sotto, così la posizione corrisponde ai pixel misurati. */
internal fun tightStyle(
    family: FontFamily,
    size: TextUnit,
    brush: Brush,
    weight: FontWeight? = null,
) = TextStyle(
    fontFamily = family,
    fontSize = size,
    fontWeight = weight,
    brush = brush,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
fun LockReplica(
    onCameraLaunch: () -> Unit,
    onWeatherClick: () -> Unit,
    unlockKey: Int = 0,
    padlock: UnlockPadlockState = UnlockPadlockState.Hidden,
    onPadlockDone: () -> Unit = {},
    /** Opacità della scorciatoia della fotocamera: sparisce quando una card della Now Bar è espansa. */
    shortcutAlpha: Float = 1f,
) {
    val context = LocalContext.current
    val fonts = remember { LockFonts.load(context) }
    // Ora al minuto (l'orologio non mostra i secondi): ogni cambio ricompone tutta la replica.
    var now by remember { mutableStateOf(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)) }
    var temperature by remember { mutableStateOf(readSystemSetting(context, "clock_weather_temperature")) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // Solo mentre la schermata è visibile: nascosta dietro il blocco si ricomponeva ogni secondo
        // (misurato il 10/12/2026: ~0,8% di un core a schermo spento). Alla ricomparsa riparte subito.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val minute = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
                if (minute != now) now = minute
                temperature = readSystemSetting(context, "clock_weather_temperature")
                delay(60_000 - System.currentTimeMillis() % 60_000)
            }
        }
    }
    val faces = remember { LockTypefaces.get(context) }
    // Colori: quelli letti dalla schermata di blocco vera, aggiornati appena il servizio la
    // rilegge e ricontrollati a ogni ricomparsa della schermata (vedi LockColorStore).
    val samples by remember { LockColorStore.samples(context) }.collectAsState()
    val refreshTick by LockColorStore.refreshTick.collectAsState()
    // Sfondo sfocato di widget e fotocamera: riletto a ogni ricomparsa e a ogni cambio di sfondo
    // (il tono misurato vale solo sullo sfondo giusto).
    // Finché il nuovo non è pronto resta il precedente.
    // Sfondo molto sfocato per i testi "a vetro" (solo con alcuni stili, vedi LockColors.clockGlass).
    val glassWallpaper by produceState<android.graphics.Bitmap?>(null, refreshTick) {
        value = withContext(Dispatchers.Default) { CoverWallpaper.blurGlass(context) }
    }
    val blurredWallpaper by produceState<ImageBitmap?>(null, refreshTick) {
        value = withContext(Dispatchers.Default) { CoverWallpaper.loadBlurred(context) }
    }
    val look by produceState(
        LockColorStore.Look(samples.firstOrNull()?.colors ?: LockColors.Measured, samples.firstOrNull()?.layout ?: LockLayout.Default),
        samples,
        refreshTick,
    ) {
        value = withContext(Dispatchers.Default) { LockColorStore.resolve(context, samples) }
    }
    val colors = look.colors
    val layout = look.layout
    // Tocco sul widget non disponibile: ogni tocco riavvia il messaggio "Aprite lo smartphone".
    var openPhoneToken by remember { mutableStateOf(0) }

    // Icona del meteo: quella vera di One UI riconosciuta nell'ultimo scatto del blocco, voltata tra
    // giorno e notte secondo alba e tramonto del posto; senza lettura recente, sole o luna.
    val night = remember(now.toLocalDate(), now.hour, now.minute) { DayNight.isNight(context) }
    val weatherReading by WeatherIcons.current(context).collectAsState()
    val weatherName = remember(weatherReading, night, now) { WeatherIcons.choose(weatherReading, night) }
    val weatherMask = remember(weatherName, layout.dateSize) {
        WeatherIcons.mask(context, weatherName, WeatherIcons.ICON_EM * layout.dateSize)
    }
    val centerX = if (layout.centered) LockLayout.CENTER_X else null
    // Carattere dell'orologio: la prima volta i caratteri vanno copiati dall'APK di One UI.
    val clockFont by produceState<ClockFont?>(null, layout.clockFont) {
        value = withContext(Dispatchers.IO) { ClockFonts.get(context, layout.clockFont) }
    }

    Box(Modifier) {
        // Data ("mar 8 dicembre", o "mar 8 dic" col meteo in fondo) e orologio con dimensioni, peso e
        // allungamenti del blocco vero.
        LockText(
            text = LockLayout.dateText(now, layout.dateShort),
            typeface = faces.date,
            variation = null,
            size = layout.dateSize,
            x = layout.dateX,
            baseline = layout.dateBaseline,
            colors = colors.date,
            glass = glassWallpaper?.let { g -> colors.dateGlass?.let { GlassFill(g, it) } },
            centerX = centerX,
            weather = if (layout.dateWeather) InlineWeather(night, temperature, weatherMask) else null,
        )
        // Orologio col carattere letto dal blocco, su una riga o su due (ore sopra i minuti).
        val font = clockFont
        if (font != null || layout.clockFont == ClockFonts.STRETCH_KEY) {
            val texts = layout.clockTexts(LockLayout.timeText(context, now))
            var first = 0
            layout.clockLines.forEachIndexed { li, line ->
                val start = first
                first += texts.getOrElse(li) { "" }.length
                LockText(
                    text = texts.getOrElse(li) { "" },
                    typeface = font?.typeface ?: faces.clock,
                    variation = { i ->
                        font?.variation(layout.clockWeight, layout.hegt(start + i))
                            ?: LockTypefaces.clockVariation(layout.clockWeight, layout.hegt(start + i))
                    },
                    size = layout.clockSize,
                    x = line.x,
                    baseline = line.baseline,
                    colors = colors.clock,
                    glass = glassWallpaper?.let { g -> colors.clockGlass?.let { GlassFill(g, it) } },
                    centerX = centerX,
                )
            }
        }

        // Widget, se lo stile del blocco li ha. Widget 1: meteo.
        if (layout.widgets) WidgetTile(x = 66f, y = layout.widgetY, blurredWallpaper, layout.widgetTone, onClick = onWeatherClick) {
            // Sul blocco vero: luna centrata a y≈433, "3°" tra y≈480 e y≈520.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.offset(y = (-8f).px()),
            ) {
                Icon(
                    imageVector = if (night) Icons.Rounded.DarkMode else Icons.Rounded.WbSunny,
                    contentDescription = null,
                    tint = colors.weather,
                    modifier = Modifier.size(52f.px()),
                )
                if (temperature != null) {
                    Text(
                        text = temperature!!,
                        style = tightStyle(
                            fonts.date,
                            36f.pxSp(),
                            Brush.linearGradient(listOf(colors.weather, colors.weather)),
                        ),
                        modifier = Modifier.offset(y = 8f.px()),
                    )
                }
            }
        }

        // Widget 2: com'è sul blocco vero, un widget non disponibile (icona del puzzle).
        if (layout.widgets) WidgetTile(x = 236f, y = layout.widgetY, blurredWallpaper, layout.widgetTone, onClick = { openPhoneToken++ }) {
            // Sul blocco vero il pezzo occupa x 286–326, y 451–502.
            SamsungPuzzleGlyph(colors.puzzle, Modifier.offset(x = (-2f).px(), y = (-2f).px()).size(65f.px()))
        }

        // Scorciatoia in basso a destra: fotocamera (cerchio di 114 px con centro in 832,755).
        // Come sul blocco vero si apre trascinandola; il tocco mostra solo il cerchio di invito.
        val shortcutTone = layout.shortcutTone
        val blurred = blurredWallpaper
        if (shortcutAlpha > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = shortcutAlpha }) { CameraShortcut(
            background = { left, top ->
                if (blurred != null && shortcutTone != null) {
                    drawWallpaperPart(blurred, left, top, shortcutTone)
                } else {
                    drawRect(ShortcutBackground)
                }
            },
            onLaunch = onCameraLaunch,
        ) {
            SamsungCameraGlyph(Modifier.size(width = 63f.px(), height = 53f.px()))
        } }

        StatusBarReplica(fonts, dark = layout.statusDark)
        UnlockPadlock(unlockKey, padlock, onPadlockDone, dark = layout.statusDark)

        if (openPhoneToken > 0) {
            OpenPhoneOverlay(
                token = openPhoneToken,
                text = stringResource(R.string.open_phone_to_continue),
                fonts = fonts,
                onFinished = { openPhoneToken = 0 },
            )
        }
    }
}

/**
 * Icona della fotocamera come la disegna One UI: corpo bianco, obiettivo ad anello, puntino.
 * Obiettivo e puntino sono trasparenti: si vede il cerchio sotto, schiarito (anello bianco al 37%,
 * centro al 5%), misurato sul blocco vero con lo sfondo scuro e con quello chiaro.
 */
@Composable
private fun SamsungCameraGlyph(modifier: Modifier) {
    Canvas(modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
        val w = size.width
        val h = size.height
        drawRoundRect(Color.White, cornerRadius = CornerRadius(w * 0.17f))
        val center = Offset(w * 0.5f, h * 0.53f)
        val dot = Offset(w * 0.17f, h * 0.19f)
        fun hole(radius: Float, at: Offset, alpha: Float) {
            drawCircle(Color.Black, radius = radius, center = at, blendMode = BlendMode.Clear)
            drawCircle(Color.White.copy(alpha = alpha), radius = radius, center = at)
        }
        hole(h * 0.36f, center, 0.37f)
        hole(h * 0.18f, center, 0.05f)
        hole(h * 0.075f, dot, 0.05f)
    }
}

/** Il lucchetto dello sblocco: nascosto, chiuso (la schermata compare dopo lo sblocco) o che si apre. */
enum class UnlockPadlockState { Hidden, Closed, Opening }

/**
 * Il lucchetto del blocco vero (al centro della barra di stato, x 458–490, y 21–63) che si apre e
 * svanisce dopo lo sblocco: l'archetto sale e la gamba destra esce dal corpo in 200 ms, poi
 * l'icona svanisce rimpicciolendosi in 280 ms. [UnlockPadlockState.Closed] lo mostra chiuso fin dal
 * primo fotogramma, finché non arriva lo sblocco. Misure in pixel dello schermo esterno.
 */
@Composable
private fun UnlockPadlock(key: Int, state: UnlockPadlockState, onDone: () -> Unit, dark: Boolean) {
    if (state == UnlockPadlockState.Hidden) return
    val open = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(key, state) {
        if (state != UnlockPadlockState.Opening) return@LaunchedEffect
        open.snapTo(0f)
        fade.snapTo(1f)
        open.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
        fade.animateTo(0f, tween(280, easing = LinearOutSlowInEasing))
        onDone()
    }
    val closed = state == UnlockPadlockState.Closed
    val color = if (dark) PadlockDark else StatusIconTint
    val left = 455f
    val top = 12f
    Canvas(
        Modifier
            .offset(x = left.px(), y = top.px())
            .size(39f.px(), 54f.px())
            .graphicsLayer {
                val f = if (closed) 1f else fade.value
                alpha = f
                val s = 0.85f + 0.15f * f
                scaleX = s
                scaleY = s
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        fun x(v: Float) = v - left
        fun y(v: Float) = v - top
        val o = if (closed) 0f else open.value
        // Archetto: gamba sinistra sempre nel corpo, arco che sale di 5 px, gamba destra che esce.
        val lift = 5f * o
        val cx = 475.75f
        val cy = 31.75f - lift
        val r = 8.75f
        val shackle = Path().apply {
            moveTo(x(cx - r), y(40f))
            lineTo(x(cx - r), y(cy))
            arcTo(Rect(x(cx - r), y(cy - r), x(cx + r), y(cy + r)), 180f, 180f, false)
            lineTo(x(cx + r), y(40f - 14f * o))
        }
        drawPath(shackle, color, style = Stroke(width = 4f, cap = StrokeCap.Butt))
        // Corpo con il foro della serratura trasparente.
        drawRoundRect(color, topLeft = Offset(x(458f), y(38f)), size = Size(33f, 26f), cornerRadius = CornerRadius(6f))
        drawCircle(Color.Black, radius = 3.2f, center = Offset(x(474.5f), y(48f)), blendMode = BlendMode.Clear)
        drawRoundRect(
            Color.Black, topLeft = Offset(x(473f), y(48f)), size = Size(3f, 8f), cornerRadius = CornerRadius(1.5f),
            blendMode = BlendMode.Clear,
        )
    }
}

/** Icona del widget non disponibile come la disegna One UI: pezzo di puzzle con incavo a sinistra. */
@Composable
private fun SamsungPuzzleGlyph(tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            addRoundRect(RoundRect(w * 0.2f, h * 0.32f, w * 0.86f, h * 0.92f, CornerRadius(w * 0.1f)))
        }
        val knob = Path().apply {
            addOval(Rect(center = Offset(w * 0.53f, h * 0.24f), radius = w * 0.13f))
        }
        val notch = Path().apply {
            addOval(Rect(center = Offset(w * 0.2f, h * 0.62f), radius = w * 0.12f))
        }
        val shape = Path.combine(PathOperation.Union, body, knob)
        drawPath(Path.combine(PathOperation.Difference, shape, notch), tint)
    }
}

/**
 * Riempimento "a vetro": [bitmap] è lo sfondo molto sfocato ([CoverWallpaper.blurGlass]), [matrix]
 * la matrice di colore letta dal blocco (righe R, G, B: tre coefficienti e l'offset).
 */
private class GlassFill(bitmap: android.graphics.Bitmap, matrix: FloatArray) {
    val shader = android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
        val s = CoverWallpaper.GLASS_SCALE.toFloat()
        setLocalMatrix(android.graphics.Matrix().apply { setScale(s, s) })
    }
    val filter = android.graphics.ColorMatrixColorFilter(
        floatArrayOf(
            matrix[0], matrix[1], matrix[2], 0f, matrix[3],
            matrix[4], matrix[5], matrix[6], 0f, matrix[7],
            matrix[8], matrix[9], matrix[10], 0f, matrix[11],
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}

/**
 * Meteo in fondo alla riga della data: icona e temperatura, se nota. [icon] è la maschera dell'icona
 * vera ([WeatherIcons.mask]); senza, una luna o un sole disegnati qui ([night]).
 */
private class InlineWeather(val night: Boolean, val temperature: String?, val icon: android.graphics.Bitmap? = null)

/**
 * Testo del blocco disegnato carattere per carattere con un `Paint`, perché ogni cifra
 * dell'orologio può avere il suo `HEGT`. [variation] dà le variazioni del carattere [i]-esimo;
 * la sfumatura va dal primo all'ultimo pixel del testo, come la misura [LockColorSampler].
 * Con [centerX] il testo (meteo compreso) è centrato lì invece di cominciare in [x].
 */
@Composable
private fun LockText(
    text: String,
    typeface: Typeface?,
    /** Variazioni del carattere i-esimo; null se il carattere le ha già. */
    variation: ((Int) -> String?)?,
    size: Float,
    x: Float,
    baseline: Float,
    colors: List<Color>,
    centerX: Float? = null,
    weather: InlineWeather? = null,
    glass: GlassFill? = null,
) {
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    Canvas(Modifier.fillMaxSize()) {
        // Prima si azzerano le variazioni: il Paint non le riapplica se la stringa è uguale alla
        // precedente, e il carattere di base appena impostato resterebbe al peso 400.
        paint.fontVariationSettings = null
        paint.typeface = typeface
        paint.textSize = size
        val xs = FloatArray(text.length)
        // Posizioni relative all'origine del primo carattere; lo spostamento si decide alla fine.
        var cursor = 0f
        var inkLeft = Float.MAX_VALUE
        var inkRight = -Float.MAX_VALUE
        val bounds = android.graphics.RectF()
        val path = android.graphics.Path()
        for (i in text.indices) {
            if (typeface != null) variation?.invoke(i)?.let { paint.fontVariationSettings = it }
            xs[i] = cursor
            path.reset()
            paint.getTextPath(text, i, i + 1, 0f, 0f, path)
            path.computeBounds(bounds, true)
            if (!bounds.isEmpty) {
                inkLeft = minOf(inkLeft, cursor + bounds.left)
                inkRight = maxOf(inkRight, cursor + bounds.right)
            }
            cursor += paint.measureText(text, i, i + 1)
        }
        if (inkRight <= inkLeft) return@Canvas

        // Meteo: icona e temperatura dopo il testo (misure in WeatherIcons, o in LockLayout.WEATHER_*
        // per la luna disegnata qui).
        var icon: android.graphics.Path? = null
        var iconBox: android.graphics.RectF? = null
        var temperatureX = 0f
        if (weather != null) {
            val textGap: Float
            if (weather.icon != null) {
                val side = WeatherIcons.ICON_EM * size
                val left = cursor + WeatherIcons.GAP_EM * size
                val top = -WeatherIcons.RISE_EM * size - side / 2
                iconBox = android.graphics.RectF(left, top, left + side, top + side)
                inkRight = left + side
                textGap = WeatherIcons.TEXT_GAP_EM
            } else {
                val side = LockLayout.WEATHER_ICON_EM * size
                val left = cursor + LockLayout.WEATHER_GAP_EM * size
                val centerY = -LockLayout.WEATHER_ICON_RISE_EM * size
                icon = weatherIcon(weather.night, left + side / 2, centerY, side)
                inkRight = left + side
                textGap = LockLayout.WEATHER_TEXT_GAP_EM
            }
            weather.temperature?.let { t ->
                if (typeface != null) variation?.invoke(0)?.let { paint.fontVariationSettings = it }
                temperatureX = inkRight + textGap * size
                path.reset()
                paint.getTextPath(t, 0, t.length, 0f, 0f, path)
                path.computeBounds(bounds, true)
                if (!bounds.isEmpty) inkRight = temperatureX + bounds.right
            }
        }

        val shift = if (centerX != null) centerX - (inkLeft + inkRight) / 2 else x
        val argb = if (colors.size >= 2) colors.map { it.toArgb() }.toIntArray() else IntArray(2) { colors.first().toArgb() }
        if (glass != null) {
            // A vetro: lo sfondo molto sfocato (in coordinate dello schermo) ricolorato con la matrice letta.
            paint.isFilterBitmap = true
            paint.shader = glass.shader
            paint.colorFilter = glass.filter
        } else {
            paint.colorFilter = null
            paint.shader = android.graphics.LinearGradient(
                inkLeft + shift, 0f, inkRight + shift, 0f, argb, null, android.graphics.Shader.TileMode.CLAMP,
            )
        }
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            for (i in text.indices) {
                if (typeface != null) variation?.invoke(i)?.let { paint.fontVariationSettings = it }
                c.drawText(text, i, i + 1, xs[i] + shift, baseline, paint)
            }
            val mask = weather?.icon
            if (iconBox != null && mask != null) {
                // Maschera alfa: il Paint ci mette il suo colore, la sfumatura o il vetro.
                iconBox.offset(shift, baseline)
                paint.isFilterBitmap = true
                c.drawBitmap(mask, null, iconBox, paint)
            }
            if (icon != null) {
                icon.offset(shift, baseline)
                c.drawPath(icon, paint)
            }
            if (icon != null || iconBox != null) {
                weather?.temperature?.let { t ->
                    if (typeface != null) variation?.invoke(0)?.let { paint.fontVariationSettings = it }
                    c.drawText(t, temperatureX + shift, baseline, paint)
                }
            }
        }
    }
}

/**
 * Icona del meteo nella riga della data, larga [side] e centrata in ([cx], [cy]): luna crescente
 * piena (incavo in alto a destra, come sul blocco vero) o sole con otto raggi.
 */
private fun weatherIcon(night: Boolean, cx: Float, cy: Float, side: Float): android.graphics.Path {
    val r = side / 2
    val dir = android.graphics.Path.Direction.CW
    if (night) {
        val disc = android.graphics.Path().apply { addCircle(cx, cy, r, dir) }
        val bite = android.graphics.Path().apply { addCircle(cx + r * 0.62f, cy - r * 0.55f, r * 0.78f, dir) }
        disc.op(bite, android.graphics.Path.Op.DIFFERENCE)
        return disc
    }
    val sun = android.graphics.Path().apply { addCircle(cx, cy, r * 0.46f, dir) }
    val ray = r * 0.11f
    for (k in 0 until 8) {
        val a = Math.toRadians(45.0 * k)
        val px = cx + (r * 0.8f) * kotlin.math.cos(a).toFloat()
        val py = cy + (r * 0.8f) * kotlin.math.sin(a).toFloat()
        sun.addCircle(px, py, ray * 1.4f, dir)
    }
    return sun
}

/**
 * Disegna la parte di sfondo sfocato che sta sotto un elemento il cui angolo in alto a sinistra è
 * in ([left], [top]) sullo schermo, con il tono misurato sul blocco vero.
 */
internal fun DrawScope.drawWallpaperPart(blurred: ImageBitmap, left: Float, top: Float, tone: LockLayout.Tone) {
    val s = CoverWallpaper.SCALE.toFloat()
    drawImage(
        image = blurred,
        srcOffset = IntOffset((left / s).roundToInt(), (top / s).roundToInt()),
        srcSize = IntSize((size.width / s).roundToInt(), (size.height / s).roundToInt()),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        filterQuality = FilterQuality.Low,
        colorFilter = tone.filter,
    )
}

/**
 * Riquadro di un widget: mostra la parte di sfondo sfocato che ha sotto, come il blocco vero.
 * [x] e [y] sono la posizione sullo schermo, che coincide con quella nello sfondo.
 */
@Composable
private fun WidgetTile(
    x: Float,
    y: Float,
    blurred: ImageBitmap?,
    tone: LockLayout.Tone,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val side = 140f
    Box(
        modifier = Modifier
            .offset(x = x.px(), y = y.px())
            .size(side.px())
            .clip(RoundedCornerShape(38f.px()))
            .drawBehind {
                if (blurred == null) {
                    drawRect(WidgetBackground)
                    return@drawBehind
                }
                drawWallpaperPart(blurred, x, y, tone)
            }
            .widgetPress(onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Barra di stato della FlexWindow: sullo schermo esterno non c'è una barra di sistema
 * (Samsung la disegna dentro le sue finestre), quindi la ridisegniamo. Misure dal blocco vero:
 * al massimo 3 icone delle notifiche di 37 px centrate a y=41,5, la prima a x=56,5, una ogni 43 px, poi
 * un puntino se ce ne sono altre (raggio 2 dp, centro 181,5, 41,5, colore delle icone); batteria a pillola
 * in y 22–60 che finisce a x=907 e si allarga a sinistra con il fulmine o la foglia.
 */
@Composable
private fun StatusBarReplica(fonts: LockFonts, dark: Boolean) {
    val iconTint = if (dark) DarkStatusInk else StatusIconTint
    val full = if (dark) DarkStatusInk else BatteryFull
    val empty = if (dark) DarkBatteryEmpty else BatteryEmpty
    val digits = if (dark) DarkBatteryText else BatteryText
    val icons by StatusIconRepository.icons.collectAsState()
    icons.forEachIndexed { i, icon ->
        val bitmap = remember(icon.bitmap) { icon.bitmap.asImageBitmap() }
        Image(
            bitmap = bitmap,
            contentDescription = null,
            // Le icone che System UI non considera in scala di grigi restano con i loro colori.
            colorFilter = if (icon.tinted) ColorFilter.tint(iconTint) else null,
            modifier = Modifier
                .offset(x = (38f + 43f * i).px(), y = 23f.px())
                .size(StatusIconRepository.ICON_PX.toFloat().px()),
        )
    }
    val overflow by StatusIconRepository.overflow.collectAsState()
    if (overflow) {
        Canvas(Modifier.offset(x = (38f + 43f * icons.size).px(), y = 23f.px()).size(37f.px())) {
            // System UI: `overflow_dot_radius` 2 dp (4,75 px); centro misurato a 14,5 px dall'inizio del posto.
            drawCircle(iconTint, radius = 4.75f / 37f * size.width, center = Offset(14.5f / 37f * size.width, size.height / 2f))
        }
    }

    val battery = rememberBattery() ?: return
    // Impaginazione misurata sul blocco vero (12/12/2026, livelli 5, 11, 60, 99 e 100, normale, in
    // carica e col risparmio energetico). La pillola finisce sempre a x=907,5 ed è larga almeno 64,5 px.
    // Senza icona le cifre sono centrate a x=875,25 (anche "100" ci sta). Con il fulmine o la foglia
    // le cifre finiscono a x≈893,3, l'icona sta 5,2 px prima delle cifre e la pillola si allarga a
    // sinistra quanto serve: con "100" e un'icona arriva a x=810.
    val digitsStyle = tightStyle(fonts.status, BATTERY_TEXT_PX.pxSp(), Brush.linearGradient(listOf(digits, digits)))
    val text = battery.level.toString()
    val measurer = rememberTextMeasurer()
    val textWidth = remember(text, digitsStyle, measurer) { measurer.measure(text, digitsStyle).size.width.toFloat() }
    // Regole di System UI (`SamsungBatteryMeterDrawable.draw`, verificate sul blocco vero il 20/12/2026
    // ai livelli 3, 5, 10, 15 e 16, con e senza carica):
    // - dal 96% la pillola è piena;
    // - tra il 5% e il 15% la parte carica è larga sempre il 15%, rossa se non è in carica;
    // - fino al 4% senza carica tutta la pillola ha il colore pieno e al posto dell'icona c'è un "!"
    //   rosso (anche col risparmio energetico); in carica la parte carica è vuota.
    val warning = battery.level <= 4 && !battery.charging
    val fill = when {
        battery.level >= 96 || warning -> 1f
        battery.level <= 4 -> 0f
        battery.level <= 15 -> 0.15f
        else -> battery.level / 100f
    }
    val fillColor = if (battery.level in 5..15 && !battery.charging) BatteryCritical else full
    val context = LocalContext.current
    val withIcon = battery.charging || battery.powerSave || warning
    val textRight = if (withIcon) 893.3f else 875.25f + textWidth / 2f
    // Bordo destro del disegno dell'icona.
    val iconRight = textRight - textWidth - 5.2f
    val left = if (withIcon) {
        minOf(843f, iconRight - if (battery.charging) 27f else 28.5f)
    } else {
        843f
    }
    val width = 907.5f - left
    Box(
        modifier = Modifier
            .offset(x = left.px(), y = 22.5f.px())
            .size(width = width.px(), height = 38f.px())
            .clip(RoundedCornerShape(50))
            .drawBehind {
                // System UI arrotonda per difetto la larghezza in pixel e disegna il fondo semitrasparente
                // solo nella parte scarica: sopra il fondo la parte carica veniva più chiara (244 invece di 227).
                val filled = floor(size.width * fill)
                drawRect(empty, topLeft = Offset(filled, 0f), size = size.copy(width = size.width - filled))
                drawRect(fillColor, size = size.copy(width = filled))
            },
    ) {
        if (battery.charging) {
            // Il fulmine occupa x 1–15 della sua area.
            Canvas(Modifier.offset(x = (iconRight - 15f - left).px(), y = (31f - 22.5f).px()).size(16f.px(), 19f.px())) {
                val sx = size.width / 16f
                val sy = size.height / 19f
                val bolt = Path().apply {
                    moveTo(10f * sx, 0f)
                    lineTo(1f * sx, 11f * sy)
                    lineTo(7f * sx, 11f * sy)
                    lineTo(5f * sx, 19f * sy)
                    lineTo(15f * sx, 7.5f * sy)
                    lineTo(9f * sx, 7.5f * sy)
                    lineTo(11.5f * sx, 0f)
                    close()
                }
                drawPath(bolt, digits)
            }
        }
        if (warning) {
            // Il "!" è l'icona di System UI (`stat_sys_battery_warning_background_off`, vettore 9×11,
            // già rosso: non va tinto), alla stessa scala della foglia. Sul blocco vero il disegno sta
            // in x 859–864, y 32–52 (baricentro 861,7, 40,9), con la cifra "3" che finisce dove finiscono le altre.
            val mark = remember { SystemRes.drawable(context, "stat_sys_battery_warning_background_off") }
            if (mark != null) {
                Canvas(Modifier.offset(x = (iconRight - 21.3f - left).px(), y = (26.5f - 22.5f).px()).size(23.4f.px(), 28.6f.px())) {
                    mark.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                    mark.draw(drawContext.canvas.nativeCanvas)
                }
            }
        }
        if (battery.powerSave && !battery.charging && !warning) {
            // La foglia è l'icona di System UI (`stat_sys_battery_background_off_power_saving_mode`,
            // vettore 9×10 con il disegno in 1–8 × 2–8): alta y 34–49, il disegno occupa x 2,6–21,6 dell'area.
            val leaf = remember { SystemRes.drawable(context, "stat_sys_battery_background_off_power_saving_mode") }
            if (leaf != null) {
                Canvas(Modifier.offset(x = (iconRight - 21.6f - left).px(), y = (28.6f - 22.5f).px()).size(23.4f.px(), 26f.px())) {
                    leaf.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                    leaf.setTint(digits.toArgb())
                    leaf.draw(drawContext.canvas.nativeCanvas)
                }
            }
        }
        // Su una riga sola: in un'area fissa di 50 px "100" andava a capo e restava tagliato.
        Text(
            text = text,
            style = digitsStyle,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.align(Alignment.CenterStart).offset(x = (textRight - textWidth - left).px()),
        )
    }
}

/**
 * Cifre della batteria: One UI Sans peso 600 a 29 px. Misurate sul blocco vero dalla larghezza e
 * dall'altezza di "5", "11", "60", "99" e "100" (con 700 a 30 px erano 1–3 px più larghe).
 */
private const val BATTERY_TEXT_PX = 29f
private const val BATTERY_TEXT_WEIGHT = 600

private data class BatteryInfo(val level: Int, val charging: Boolean, val powerSave: Boolean)

/** Percentuale e stato di carica della batteria, aggiornati quando cambiano. */
@Composable
private fun rememberBattery(): BatteryInfo? {
    val context = LocalContext.current
    var info by remember { mutableStateOf<BatteryInfo?>(null) }
    DisposableEffect(context) {
        fun read(intent: Intent?) {
            val raw = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                (status == BatteryManager.BATTERY_STATUS_FULL && (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0)
            val powerSave = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
            if (raw >= 0 && scale > 0) info = BatteryInfo(raw * 100 / scale, charging, powerSave)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                    info = info?.copy(powerSave = c.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
                } else {
                    read(intent)
                }
            }
        }
        read(context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }
    return info
}

/** Legge un'impostazione di sistema di Samsung; null se non c'è o non è leggibile. */
fun readSystemSetting(context: Context, key: String): String? = try {
    Settings.System.getString(context.contentResolver, key)
} catch (e: SecurityException) {
    Log.w(TAG, "Impostazione $key non leggibile", e)
    null
}

/** Caratteri del blocco vero, presi dal telefono senza copiarli nell'app. */
/** Caratteri per i testi in Compose; orologio e data usano [LockTypefaces] con un `Paint`. */
internal class LockFonts(val date: FontFamily, val status: FontFamily, val regular: FontFamily) {
    companion object {
        private const val DATE_FILE = LockTypefaces.DATE_FILE

        @Suppress("UNUSED_PARAMETER")
        fun load(context: Context): LockFonts {
            return LockFonts(
                date = oneUiSans(LockTypefaces.DATE_WEIGHT),
                status = oneUiSans(BATTERY_TEXT_WEIGHT),
                regular = oneUiSans(400),
            )
        }

        private fun oneUiSans(weight: Int): FontFamily = try {
            FontFamily(
                Typeface.Builder(File(DATE_FILE))
                    .setFontVariationSettings("'wght' $weight")
                    .build(),
            )
        } catch (e: Exception) {
            Log.w(TAG, "One UI Sans non disponibile", e)
            FontFamily.Default
        }
    }
}
