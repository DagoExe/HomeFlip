package com.homefilp.ui

import android.app.Notification
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.media.session.PlaybackState
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.homefilp.media.MediaRepository
import com.homefilp.media.NowPlaying
import com.homefilp.media.OngoingCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private const val TAG = "HomeFilp/NowBar"

// ---------------------------------------------------------------- attività in corso espansa

/**
 * Card espansa di un'attività in corso, come sul blocco vero (timer, 10/12/2026): 874×266 px con il
 * fondo in basso a 211 px dal bordo (sopra la zona delle fotocamere), angoli di 36 dp. In alto
 * l'icona in un quadrato arrotondato (44 dp, raggio 18 dp) col colore della notifica, il cronometro
 * a 26 sp (o il testo principale) e il testo secondario a 14 sp; in basso le azioni della notifica
 * a tutta larghezza, separate da una linea. Il fondo è lo sfondo sfocato schiarito, con un alone del
 * colore dell'app a sinistra (`NowBarCardGradientView`).
 */
@Composable
fun OngoingExpanded(
    card: OngoingCard,
    blurred: ImageBitmap?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val glow = card.glow?.let { Color(it) } ?: card.iconBackground.takeIf { it != 0 }?.let { Color(it) }
    val shape = RoundedCornerShape(ExpandedRadius)
    val chronometer = card.chronometerView != null || card.chronometerBase != null
    // Altezza secondo il contenuto: col cronometro 266 px (112 dp), con due testi 247 px (104 dp).
    val height = if (chronometer) ExpandedHeight else ExpandedTextHeight
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .onGloballyPositioned { origin = it.boundsInWindow().topLeft }
            .clip(shape)
            .drawBehind {
                if (blurred != null) {
                    drawWallpaperPart(blurred, origin.x, origin.y, ExpandedTone)
                } else {
                    drawRect(Color(0xFF45494F))
                }
                if (glow != null) {
                    val center = Offset(ExpandedPad.toPx() + ExpandedIconBg.toPx() / 2, size.height * 0.35f)
                    val radius = size.width * 0.42f
                    scale(1f, 1.3f, pivot = center) {
                        drawCircle(
                            Brush.radialGradient(listOf(glow.copy(alpha = 0.45f), glow.copy(alpha = 0f)), center, radius),
                            radius,
                            center,
                        )
                    }
                }
            }
            .border(0.5.dp, Color(0x33FFFFFF), shape)
            .clickable(onClick = onOpen),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height - ExpandedActionsHeight)
                    .padding(start = ExpandedPad, end = ExpandedPad, top = ExpandedPad),
            ) {
                ExpandedIcon(card)
                Spacer(Modifier.width(ExpandedTextGap))
                // Sul blocco vero le cifre del cronometro iniziano 41 px sotto il bordo della card; il
                // testo principale (Maps) 46 px, senza spostamento.
                Column(
                    Modifier
                        .weight(1f)
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .offset(y = if (chronometer) TextShift else 0.dp),
                ) {
                    val chronometerView = card.chronometerView
                    val white = Color(0xFFFAFAFF)
                    when {
                        chronometerView != null && RemoteChronometer(chronometerView, ExpandedChronometerSp, white, weight = 400) -> Unit
                        card.chronometerBase != null -> Text(
                            text = chronometerText(card.chronometerBase, card.chronometerCountDown),
                            style = TextStyle(color = white, fontSize = ExpandedChronometerSp.sp, fontFamily = oneUiSans(400)),
                            maxLines = 1,
                        )
                        else -> card.primary?.let {
                            Text(
                                text = it.toString(),
                                style = TextStyle(color = white, fontSize = ExpandedMainSp.sp, fontFamily = oneUiSans(600)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Con il cronometro il testo principale ("Timer") non compare: sotto c'è il secondario.
                    val second = card.secondary?.toString()?.takeIf { it.isNotBlank() }
                        ?: if (card.chronometerView != null || card.chronometerBase != null) card.primary?.toString() else null
                    second?.let {
                        Text(
                            modifier = Modifier.padding(top = SecondGap),
                            text = it,
                            style = TextStyle(
                                color = Color(0xFFFAFAFF),
                                fontSize = ExpandedSecondSp.sp,
                                fontFamily = oneUiSans(400),
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val side = card.sideIcon.takeIf { card.appIcon }
                if (side != null) {
                    val bitmap = remember(side) {
                        try {
                            // Ridisegnata su una bitmap nuova: `toBitmap()` di una BitmapDrawable
                            // restituisce la bitmap originale e perde la tinta (nera per Maps).
                            side.loadDrawable(context)?.let { d ->
                                val w = d.intrinsicWidth.coerceAtLeast(1)
                                val h = d.intrinsicHeight.coerceAtLeast(1)
                                android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also {
                                    d.setBounds(0, 0, w, h)
                                    d.draw(android.graphics.Canvas(it))
                                }.asImageBitmap()
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Icona della Now Bar non caricabile", e)
                            null
                        }
                    }
                    bitmap?.let {
                        // Freccia di Maps: 72 px su 36 dp, a 46 px dal bordo destro, centrata a 81 px dall'alto.
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 8.dp, end = SideIconEnd, top = SideIconTop)
                                .size(SideIconSize),
                        )
                    }
                }
            }
            if (card.allActions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ExpandedActionsHeight)
                        .padding(horizontal = ExpandedPad),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    card.allActions.forEachIndexed { i, action ->
                        if (i > 0) {
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(16.dp)
                                    .background(Color(0x40FFFFFF)),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clickable { sendAction(action) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = action.title?.toString().orEmpty(),
                                style = TextStyle(
                                    color = Color(0xFFFAFAFF),
                                    fontSize = ExpandedActionSp.sp,
                                    fontFamily = oneUiSans(650),
                                    textAlign = TextAlign.Center,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun sendAction(action: Notification.Action) {
    try {
        action.actionIntent?.send()
    } catch (e: Exception) {
        Log.w(TAG, "Azione ${action.title} non eseguibile", e)
    }
}

/** L'icona nel quadrato arrotondato: col colore della notifica, oppure l'icona dell'app (Maps). */
@Composable
private fun ExpandedIcon(card: OngoingCard) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(ExpandedIconRadius)
    val background = card.iconBackground
    if (card.appIcon) {
        val appIcon = remember(card.packageName) {
            try {
                context.packageManager.getApplicationIcon(card.packageName)
            } catch (e: Exception) {
                null
            }
        }
        if (appIcon != null) {
            Canvas(Modifier.size(ExpandedIconBg)) {
                appIcon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                appIcon.draw(drawContext.canvas.nativeCanvas)
            }
            return
        }
    }
    val icon = rememberCardIcon(card)
    Box(
        modifier = Modifier
            .size(ExpandedIconBg)
            .clip(shape)
            .background(Color(background)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) CardIconCanvas(icon, Modifier.size(ExpandedIcon))
    }
}

/** Misure della card espansa (risorse dell'Always On Display e scatto del blocco vero). */
private val ExpandedHeight = 112.dp
private val ExpandedTextHeight = 104.dp
private val SideIconSize = 36.dp
private val SideIconEnd = 2.dp
private val SideIconTop = 1.dp
private val ExpandedActionsHeight = 48.dp
private val ExpandedPad = 14.dp
private val ExpandedRadius = 36.dp
private val ExpandedIconBg = 44.dp
private val ExpandedIcon = 25.dp
private val ExpandedIconRadius = 18.dp
private val ExpandedTextGap = 13.7.dp
private const val ExpandedChronometerSp = 26f
private const val ExpandedMainSp = 17f
/** Azioni: larghezza di "Annulla" sul blocco vero (104 px) = 13 sp marcato. */
private const val ExpandedActionSp = 13f
/** Sotto il cronometro: `..._chronometer_text_text_size_when_secondary`, 13 sp. */
private const val ExpandedSecondSp = 13f
private val TextShift = (-4.6).dp
private val SecondGap = 2.5.dp

/** Fondo della card espansa: lo sfondo sfocato schiarito (misurato sul blocco vero, sfondo scuro). */
private val ExpandedTone = com.homefilp.ui.LockLayout.Tone(
    // One UI sfoca molto più di noi (preset 106, raggio 300): fit sullo scatto, scarto ~7 livelli.
    gain = floatArrayOf(0.29f, 0.28f, 0.27f),
    offset = floatArrayOf(58f, 64f, 71f),
)

/** Distanza del fondo della card espansa dal bordo basso: appena sopra le fotocamere (209 px). */
val OngoingExpandedBottom = 89.dp
/** Card larga 874 px (`expandCardWidth` nel log): 37 px per lato. */
val OngoingExpandedSide = 15.5.dp

// ---------------------------------------------------------------- musica espansa

/**
 * Musica espansa a tutto schermo, come sul blocco vero (layout `sub_launcher_nowbar_media_expand_
 * fullscreen_view_holder`): copertina a tutto schermo scurita; in alto l'uscita audio ("Questo
 * smartphone") e il tasto per cambiarla; titolo (30 dp) con l'icona dell'app e artista (20 dp),
 * centrati; barra di avanzamento a onda col colore acceso della copertina; tempi; cinque tasti
 * (azione dell'app, indietro, pausa, avanti, azione dell'app). Tocco sullo sfondo: apre l'app.
 * Scorrimento verso il basso o Indietro: si chiude.
 */
@Composable
fun MediaExpanded(
    track: NowPlaying,
    onCollapse: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val colors by produceState(DefaultMediaColors, track.art) {
        value = track.art?.let { art -> withContext(Dispatchers.Default) { mediaColors(art) } } ?: DefaultMediaColors
    }
    val collapse by rememberUpdatedState(onCollapse)
    val open by rememberUpdatedState(onOpen)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > CollapseDragPx) collapse() },
                ) { change, dy ->
                    change.consume()
                    total += dy
                }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { open() }) },
    ) {
        track.art?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = remember(colors.primary) { artTint(colors.primary) },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(Modifier.fillMaxSize()) {
            // Uscita audio.
            Row(
                modifier = Modifier
                    .padding(start = MediaSide, top = 20.dp)
                    .width(348.dp)
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = remember(track) { outputName(context) },
                    style = TextStyle(color = Color(0xFFFCFCFF), fontSize = dpToSp(15f), fontFamily = oneUiSans(600)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                val output = remember { SystemRes.drawable(context, "media_output", SystemRes.AOD) }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { showOutputSwitcher(context) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (output != null) {
                        Canvas(Modifier.size(22.dp)) {
                            output.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                            output.setTint(0xFFFCFCFF.toInt())
                            output.draw(drawContext.canvas.nativeCanvas)
                        }
                    }
                }
            }
            // Titolo con l'icona dell'app, e artista.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 21.dp, start = MediaSide, end = MediaSide)
                    .height(40.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val icon = remember(track.appIcon) {
                    try {
                        track.appIcon?.loadDrawable(context)
                    } catch (e: Exception) {
                        null
                    }
                }
                if (icon != null) {
                    Canvas(Modifier.size(27.dp)) {
                        icon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                        icon.setTint(android.graphics.Color.WHITE)
                        icon.draw(drawContext.canvas.nativeCanvas)
                    }
                    Spacer(Modifier.width(9.dp))
                }
                Text(
                    text = track.title.ifBlank { track.appName },
                    style = TextStyle(color = Color.White, fontSize = dpToSp(30f), fontFamily = oneUiSans(600)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = track.artist,
                style = TextStyle(color = Color.White, fontSize = dpToSp(20f), fontFamily = oneUiSans(400), textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = MediaSide, end = MediaSide)
                    .height(27.dp),
            )
            // Avanzamento.
            var position by remember { mutableLongStateOf(track.positionNow()) }
            LaunchedEffect(track) {
                while (true) {
                    position = track.positionNow()
                    delay(250)
                }
            }
            var dragFraction by remember { mutableStateOf<Float?>(null) }
            val duration = track.durationMs
            val fraction = dragFraction ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
            WaveSeekBar(
                fraction = fraction,
                playing = track.isPlaying,
                colors = colors,
                onDrag = { dragFraction = it },
                onRelease = { f ->
                    dragFraction = null
                    if (duration > 0) {
                        val ms = (f * duration).toLong()
                        MediaRepository.seekTo(ms)
                        position = ms
                    }
                },
                modifier = Modifier
                    .padding(top = SeekTop, start = MediaSide, end = MediaSide)
                    .fillMaxWidth()
                    .height(SeekHeight),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = MediaSide, end = MediaSide)
                    .height(16.dp),
            ) {
                val timeStyle = TextStyle(color = Color(0xFFFCFCFF), fontSize = dpToSp(13.8125f), fontFamily = oneUiSans(600))
                Text(timeText(if (duration > 0) (fraction * duration).toLong() else position), style = timeStyle, modifier = Modifier.weight(1f))
                if (duration > 0) Text(timeText(duration), style = timeStyle)
            }
            // Tasti: azione dell'app, indietro, pausa, avanti, azione dell'app.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = ControllerTop)
                    .height(58.dp),
                horizontalArrangement = Arrangement.spacedBy(ButtonGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val custom = track.customActions
                CustomActionButton(track.packageName, custom.getOrNull(0))
                VectorButton(Icons.Rounded.SkipPrevious, track.canSkipPrevious) { MediaRepository.previous() }
                VectorButton(if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, true) { MediaRepository.playPause() }
                VectorButton(Icons.Rounded.SkipNext, track.canSkipNext) { MediaRepository.next() }
                CustomActionButton(track.packageName, custom.getOrNull(1))
            }
        }
        // Barretta in basso a sinistra delle fotocamere.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = HandleX, y = -HandleBottom)
                .size(HandleWidth, HandleHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.3f)),
        )
    }
}

/**
 * Barra di avanzamento della musica espansa (`WaveViewSeekbar`): linea spessa 5 dp, la parte
 * ascoltata nel colore acceso della copertina con l'onda sopra mentre suona, la parte restante
 * bianca semitrasparente; pallino di 23 dp col bordo bianco e un alone.
 */
@Composable
private fun WaveSeekBar(
    fraction: Float,
    playing: Boolean,
    colors: MediaColors,
    onDrag: (Float) -> Unit,
    onRelease: (Float) -> Unit,
    modifier: Modifier,
) {
    var width by remember { mutableFloatStateOf(1f) }
    var last by remember { mutableFloatStateOf(0f) }
    val drag by rememberUpdatedState(onDrag)
    val release by rememberUpdatedState(onRelease)
    Box(
        modifier = modifier
            .onGloballyPositioned { width = it.size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { p -> last = (p.x / width).coerceIn(0f, 1f); drag(last) },
                    onDragEnd = { release(last) },
                    onDragCancel = { release(last) },
                ) { change, _ ->
                    change.consume()
                    last = (change.position.x / width).coerceIn(0f, 1f)
                    drag(last)
                }
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { p -> release((p.x / width).coerceIn(0f, 1f)) }) },
    ) {
        if (playing) {
            // Onda sopra la parte ascoltata.
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.001f))
                    .offset(y = SeekLineY - SeekWaveHeight)
                    .height(SeekWaveHeight)
                    .padding(start = 2.dp),
            ) {
                // Creste basse e larghe (fino a ~20 px sopra la linea), chiare: giallo, rosa e arancio
                // per una copertina marrone.
                MediaWave(colors.seekWaves, Modifier.fillMaxSize(), alpha = 0.75f)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val y = SeekLineY.toPx()
            val line = SeekLine.toPx()
            val r = SeekThumb.toPx() / 2
            val x = (size.width * fraction).coerceIn(r, size.width - r)
            val gap = 4.dp.toPx()
            // Parte restante.
            if (x + r + gap < size.width) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.35f),
                    topLeft = Offset(x + r + gap, y - line / 2),
                    size = Size(size.width - (x + r + gap), line),
                    cornerRadius = CornerRadius(line / 2),
                )
            }
            // Parte ascoltata.
            drawRoundRect(
                color = colors.accent,
                topLeft = Offset(0f, y - line / 2),
                size = Size(x, line),
                cornerRadius = CornerRadius(line / 2),
            )
            // Alone, pallino e bordo bianco.
            drawCircle(
                Brush.radialGradient(listOf(colors.accent.copy(alpha = 0.45f), colors.accent.copy(alpha = 0f)), Offset(x, y), r * 2.2f),
                r * 2.2f,
                Offset(x, y),
            )
            drawCircle(Color.White, r, Offset(x, y))
            drawCircle(colors.accent, r - SeekThumbRing.toPx(), Offset(x, y))
        }
    }
}

@Composable
private fun VectorButton(icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(MediaButton)
            .clip(CircleShape)
            // `media_button_oval_background`: cerchio bianco al 10% dietro indietro, pausa e avanti.
            .background(Color.White.copy(alpha = 0.1f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFFFAFAFF).copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.size(MediaVectorIcon))
    }
}

/** Azione dell'app (icona dalle sue risorse); se manca resta lo spazio vuoto, come i 5 posti di One UI. */
@Composable
private fun CustomActionButton(packageName: String, action: PlaybackState.CustomAction?) {
    val context = LocalContext.current
    val drawable = remember(packageName, action?.icon) {
        if (action == null) {
            null
        } else {
            try {
                context.createPackageContext(packageName, 0).getDrawable(action.icon)
            } catch (e: Exception) {
                Log.w(TAG, "Icona dell'azione ${action.name} non caricabile", e)
                null
            }
        }
    }
    Box(
        modifier = Modifier
            .size(MediaButton)
            .clip(CircleShape)
            .clickable(enabled = action != null) { action?.let(MediaRepository::customAction) },
        contentAlignment = Alignment.Center,
    ) {
        if (drawable != null) {
            Canvas(Modifier.size(MediaCustomIcon)) {
                drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                drawable.setTint(0xFFFAFAFF.toInt())
                drawable.draw(drawContext.canvas.nativeCanvas)
            }
        }
    }
}

/** Nome dell'uscita audio: cuffie o altoparlante esterno collegati, altrimenti "Questo smartphone". */
private fun outputName(context: Context): String {
    val audio = context.getSystemService(AudioManager::class.java)
    val external = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET,
    )
    val device = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.type in external }
    return device?.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Questo smartphone"
}

private fun showOutputSwitcher(context: Context) {
    try {
        MediaRouter2.getInstance(context).showSystemOutputSwitcher()
    } catch (e: Exception) {
        Log.w(TAG, "Selettore dell'uscita audio non disponibile", e)
    }
}

/**
 * Copertina tinta col colore principale, come sul blocco vero (fit per canale sullo scatto con una
 * copertina rossa #C6291C: schermo = 0,40/0,17/0,19 × copertina + 33/17/23; scarto 12–16 livelli).
 */
private fun artTint(primary: Color): androidx.compose.ui.graphics.ColorFilter {
    val c = floatArrayOf(primary.red, primary.green, primary.blue)
    val g = FloatArray(3) { 0.15f + 0.32f * c[it] }
    val o = FloatArray(3) { 12f + 27f * c[it] }
    return androidx.compose.ui.graphics.ColorFilter.colorMatrix(
        androidx.compose.ui.graphics.ColorMatrix(
            floatArrayOf(
                g[0], 0f, 0f, 0f, o[0],
                0f, g[1], 0f, 0f, o[1],
                0f, 0f, g[2], 0f, o[2],
                0f, 0f, 0f, 1f, 0f,
            ),
        ),
    )
}

/** MM:SS come sul blocco vero ("03:06"), H:MM:SS oltre l'ora. */
private fun timeText(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    val h = s / 3600
    return if (h > 0) "%d:%02d:%02d".format(h, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/** Misure della musica espansa: risorse dell'Always On Display, il resto dallo scatto del blocco vero. */
private val MediaSide = 28.dp
private val SeekTop = 70.71.dp
private val SeekHeight = 38.dp
private val SeekLineY = 26.dp
private val SeekLine = 5.dp
private val SeekWaveHeight = 10.dp
private val SeekThumb = 23.dp
private val SeekThumbRing = 2.5.dp
private val MediaButton = 58.dp
/** Sul blocco vero i centri dei tasti distano 175 px (73,7 dp), non 58 + 12 dp come nelle risorse. */
private val ButtonGap = 15.7.dp
/** Indietro e avanti larghi 29 px sul blocco vero: icona Material da 25 dp. */
private val MediaVectorIcon = 25.dp
/** `..._controller_margin_top` 12 dp, ma sul blocco vero i tasti stanno 6 px più in alto. */
private val ControllerTop = 9.5.dp
private val MediaCustomIcon = 36.dp
private val HandleX = 65.dp
private val HandleBottom = 10.dp
private val HandleWidth = 60.dp
private val HandleHeight = 4.dp
private const val CollapseDragPx = 150f
