package com.homefilp.ui

import android.app.PendingIntent
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Animatable
import android.app.WallpaperColors
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.util.Log
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import com.homefilp.media.MediaRepository
import com.homefilp.media.NowPlaying
import com.homefilp.media.OngoingCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val TAG = "HomeFilp/NowBar"

/** Una card della Now Bar: la musica (dalla sessione multimediale) o un'attività in corso. */
sealed interface NowBarEntry {
    val id: String

    data class Media(val track: NowPlaying) : NowBarEntry {
        override val id get() = "media"
    }

    data class Ongoing(val card: OngoingCard) : NowBarEntry {
        override val id get() = card.key
    }
}

/**
 * Misure della Now Bar della FlexWindow, lette dall'APK dell'Always On Display (il sublauncher
 * di One UI che la disegna), con i valori di One UI 9 come riserva.
 */
private class NowBarDims(private val context: Context) {
    private fun d(name: String, fallback: Float) = SystemRes.dp(context, name, fallback).dp

    val cardWidth = d("sub_launcher_nowbar_card_normal_fullscreen_width", 164f)
    val cardHeight = d("sub_launcher_nowbar_card_normal_fullscreen_height", 56f)
    val marginStart = d("sub_launcher_nowbar_main_margin_start_b7", 14f)
    val marginBottom = listOf(
        d("sub_launcher_nowbar_main_margin_bottom_one", 21f),
        d("sub_launcher_nowbar_main_margin_bottom_two", 24f),
        d("sub_launcher_nowbar_main_margin_bottom_three", 26f),
    )
    val stackOffset = listOf(
        0.dp,
        d("sub_launcher_now_bar_cardview_2nd_card_bottom_offset", 7f),
        d("sub_launcher_now_bar_cardview_3rd_card_bottom_offset", 14f),
    )
    val stroke = d("sub_launcher_now_bar_cardview_stroke_width", 0.5f)

    // Musica.
    val albumSize = d("sub_launcher_nowbar_card_media_album_art_fullscreen_size", 32f)
    val albumStart = d("sub_launcher_nowbar_card_media_album_art_fullscreen_padding_start", 11f)
    val mediaColumnWidth = d("sub_launcher_nowbar_card_media_title_actions_container_fullscreen_width", 102f)
    val mediaColumnStart = d("sub_launcher_nowbar_card_media_title_action_container_fullscreen_padding_start", 3f)
    val titleHeight = d("sub_launcher_nowbar_card_media_title_fullscreen_height", 15f)
    val titleTop = d("sub_launcher_nowbar_card_media_title_margin_fullscreen_top", 2f)
    val titleSize = SystemRes.dp(context, "sub_launcher_nowbar_card_media_main_text_fullscreen_size", 11f)
    val buttonSize = d("sub_launcher_nowbar_card_media_image_button_fullscreen_size", 30f)
    val buttonGap = d("sub_launcher_nowbar_card_media_image_button_fullscreen_padding_start", 6f)
    val waveWidth = d("sub_launcher_nowbar_card_media_wave_fullscreen_width", 114f)
    val waveHeight = d("sub_launcher_nowbar_card_media_wave_height", 9f)

    // Attività in corso.
    val padSide = d("sub_launcher_now_bar_cardview_padding_side", 10f)
    val iconBg = d("sub_launcher_now_bar_card_item_app_icon_bg_size", 32f)
    val icon = d("now_bar_card_item_app_icon_size", 22f)
    val iconMarginEnd = d("sub_launcher_now_bar_cardview_ongoing_icon_margin_end", 5f)
    val mainText = SystemRes.dp(context, "sub_launcher_now_bar_card_item_main_text_text_size", 14f)
    val subText = SystemRes.dp(context, "sub_launcher_now_bar_card_item_sub_text_text_size", 12f)
    val chronometerSimple = SystemRes.dp(context, "sub_launcher_now_bar_card_item_chronometer_on_primary_simple_text_size", 17.5f)
    val actionSize = d("sub_launcher_now_bar_card_item_action_image_size", 24f)
    val actionMarginStart = d("sub_launcher_now_bar_card_item_action_margin_start", 4f)
}

/** Colori della card, dalle risorse dell'Always On Display (sfocatura di sistema spenta sul telefono). */
private class NowBarPalette(private val context: Context) {
    private fun c(name: String, fallback: Long) = Color(SystemRes.color(context, name, fallback.toInt()))

    /** Misurato sul blocco vero (timer, sfondo scuro): non corrisponde a nessun colore delle risorse. */
    val ongoingBackground = Color(0xFF242422)
    val mainText = c("now_bar_card_view_main_text_color_lock", 0xFFFAFAFF)
    val subText = c("now_bar_card_view_sub_text_color_lock", 0x99FAFAFF)
    val mediaText = c("now_bar_media_card_view_white_color", 0xFFFCFCFF)
    val stroke = Color(0x33FFFFFF)
    val iconBackground = c("now_bar_card_item_card_icon_bg_color", 0xFFFCFCFF)
    val noArt = c("now_bar_card_media_no_albumart_background_color", 0xFF3A3A3F)
}

/**
 * La Now Bar in basso a sinistra, come sulla FlexWindow di One UI: la prima card davanti, fino a
 * due dietro che spuntano in basso (7 e 14 dp). L'ordine: attività in corso dalla più recente, poi la musica.
 */
/**
 * Ordine scelto con lo swipe, come `swapTopItemToBottomByTouch` del sublauncher: le card mandate in
 * fondo ci restano, nell'ordine in cui ci sono andate; le altre seguono l'ordine naturale davanti a
 * loro. Vive quanto il processo, così resta anche dopo aver chiuso e riaperto la schermata.
 */
private object NowBarStackOrder {
    private val buried = androidx.compose.runtime.mutableStateListOf<String>()

    fun apply(entries: List<NowBarEntry>): List<NowBarEntry> {
        val byId = entries.associateBy { it.id }
        val back = buried.mapNotNull { byId[it] }
        return entries.filter { it.id !in buried } + back
    }

    fun sendToBack(id: String, present: Collection<String>) {
        buried.retainAll(present.toSet())
        buried.remove(id)
        buried.add(id)
    }
}

/** Scambio sul blocco vero: soglia tra 40 e 54 px di spostamento, oppure oltre 3000 px/s in su. */
private val SwapThreshold = 20.dp
private const val SwapFlingSpeed = 3000f
/** La card segue il dito al 78% in su e al 30% in giù (misurato con `input swipe`). */
private const val DragUpFactor = 0.78f
private const val DragDownFactor = 0.3f
private const val DragSideFactor = 0.3f
/** Lo scambio sul blocco vero finisce in ~480 ms (`swapTopItemToBottom finished`). */
private const val SwapMs = 420

/**
 * La Now Bar in basso a sinistra, come sulla FlexWindow di One UI: la prima card davanti, fino a
 * due dietro che spuntano in basso (7 e 14 dp). Ogni card ha una profondità animata (0 davanti):
 * posizione, scala, trasparenza e contenuto la seguono. Trascinando in su la card davanti, quelle
 * dietro salgono di un posto e mostrano il contenuto; oltre la soglia, o con uno swipe veloce, la
 * card davanti va in fondo alla pila. In giù o di lato torna al suo posto.
 */
@Composable
fun NowBar(
    entries: List<NowBarEntry>,
    onMediaClick: () -> Unit,
    /** Tocco su un'attività in corso: sul blocco vero la card si espande (non apre l'app). */
    onOngoingClick: (OngoingCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    val context = LocalContext.current
    val dims = remember { NowBarDims(context) }
    val palette = remember { NowBarPalette(context) }
    val density = LocalDensity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val ordered = NowBarStackOrder.apply(entries)
    // La quarta card resta nascosta dietro: serve all'animazione quando la prima va in fondo.
    val shown = ordered.take(4)
    val visible = minOf(ordered.size, 3)
    val current by androidx.compose.runtime.rememberUpdatedState(ordered)

    val depths = remember { HashMap<String, Animatable<Float, AnimationVector1D>>() }
    val dragY = remember { Animatable(0f) }
    val dragX = remember { Animatable(0f) }
    /** Quanto le card dietro sono salite di un posto mentre si trascina (0–1). */
    val lift = remember { Animatable(0f) }
    var draggedId by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = modifier
            .padding(start = dims.marginStart, bottom = dims.marginBottom[visible - 1])
            .pointerInput(Unit) {
                val threshold = with(density) { SwapThreshold.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val top = current.firstOrNull() ?: return@awaitEachGesture
                    // Consumando il trascinamento, il tocco sulla card e i gesti della schermata si annullano.
                    val slop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    val many = current.size > 1
                    draggedId = top.id
                    val tracker = VelocityTracker()
                    tracker.addPosition(slop.uptimeMillis, slop.position)
                    var raw = slop.position - down.position
                    fun follow() {
                        val y = if (raw.y < 0f) raw.y * DragUpFactor else raw.y * DragDownFactor
                        scope.launch { dragY.snapTo(y) }
                        scope.launch { dragX.snapTo(raw.x * DragSideFactor) }
                        scope.launch { lift.snapTo(if (many) (-y / threshold).coerceIn(0f, 1f) else 0f) }
                    }
                    follow()
                    drag(slop.id) { change ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        raw = change.position - down.position
                        follow()
                    }
                    val vy = tracker.calculateVelocity().y
                    val y = if (raw.y < 0f) raw.y * DragUpFactor else raw.y * DragDownFactor
                    val swap = many && raw.y < 0f && abs(raw.y) > abs(raw.x) &&
                        (-y > threshold || vy < -SwapFlingSpeed)
                    scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f)) }
                    if (swap) {
                        // Le card dietro ripartono da dove le ha portate il dito, poi vanno al nuovo posto.
                        val p = lift.value
                        current.drop(1).take(3).forEach { e ->
                            depths[e.id]?.let { a -> scope.launch { a.snapTo(a.value - p) } }
                        }
                        scope.launch { lift.snapTo(0f) }
                        NowBarStackOrder.sendToBack(top.id, current.map { it.id })
                        Log.i(TAG, "Now Bar: ${top.id} in fondo alla pila")
                        scope.launch {
                            dragY.animateTo(0f, tween(SwapMs, easing = FastOutSlowInEasing))
                            if (draggedId == top.id) draggedId = null
                        }
                    } else {
                        scope.launch { lift.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 400f)) }
                        scope.launch {
                            dragY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 400f))
                            if (draggedId == top.id) draggedId = null
                        }
                    }
                }
            },
    ) {
        for ((index, entry) in shown.withIndex()) {
            key(entry.id) {
                val depth = remember { depths.getOrPut(entry.id) { Animatable(index.toFloat()) } }
                LaunchedEffect(index) {
                    depth.animateTo(index.toFloat(), tween(SwapMs, easing = FastOutSlowInEasing))
                }
                // Il contenuto compare mentre la card sale davanti (letto qui: decide se disegnarlo).
                val effective = depth.value - if (index > 0) lift.value else 0f
                val contentAlpha = (1f - effective).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .zIndex(-index.toFloat())
                        .graphicsLayer {
                            val d = (depth.value - if (index > 0) lift.value else 0f).coerceAtLeast(0f)
                            val o1 = dims.stackOffset[1].toPx()
                            val o2 = dims.stackOffset[2].toPx()
                            translationY = when {
                                d <= 1f -> o1 * d
                                else -> o1 + (o2 - o1) * (d - 1f).coerceAtMost(1f)
                            }
                            // Sul blocco vero (contorni sullo scatto): seconda card al 94%, terza all'80%
                            // (`SHOW_LAST_CARD scale=0.8 translationY=33` nel log), scalate attorno al centro
                            // come le View: spuntano 12 e 20 px sotto la prima.
                            val s = when {
                                d <= 1f -> 1f - 0.06f * d
                                d <= 2f -> 0.94f - 0.14f * (d - 1f)
                                else -> 0.8f
                            }
                            scaleX = s
                            scaleY = s
                            alpha = (3f - d).coerceIn(0f, 1f)
                            if (entry.id == draggedId) {
                                translationY += dragY.value
                                translationX = dragX.value
                            }
                        }
                        .size(dims.cardWidth, dims.cardHeight),
                ) {
                    val onTop = index == 0
                    when (entry) {
                        is NowBarEntry.Media -> MediaCard(entry.track, dims, palette, contentAlpha, onClick = { if (onTop) onMediaClick() })
                        is NowBarEntry.Ongoing -> OngoingCardView(entry.card, dims, palette, contentAlpha, onClick = { if (onTop) onOngoingClick(entry.card) })
                    }
                    // Le card dietro sul blocco vero sono appena più chiare del loro fondo: con un timer
                    // (#242422) la seconda è #30332F e la terza #2B2E2B, cioè bianco al 5,5% e al 3%.
                    val veil = when {
                        effective <= 1f -> 0.055f * effective.coerceAtLeast(0f)
                        effective <= 2f -> 0.055f - 0.025f * (effective - 1f)
                        else -> 0.03f
                    }
                    if (veil > 0.001f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = veil)),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- musica

/** Colori della card della musica ricavati dalla copertina. */
/** [accent]: il colore acceso della barra di avanzamento nella card espansa (giallo #FDE52F per una copertina gialla). */
internal data class MediaColors(
    val top: Color,
    val bottom: Color,
    val waves: List<Color>,
    val accent: Color = Color(0xFFE8E8F0),
    /** Colore principale della copertina: tinge lo sfondo della musica espansa. */
    val primary: Color = Color(0xFF808080),
    /** Creste dell'onda sulla barra di avanzamento: il colore acceso schiarito, tinte a 0 e ±25°. */
    val seekWaves: List<Color> = listOf(Color(0xFFF0F0F8), Color(0xFFE0E0EC), Color(0xFFF4F0EC)),
)

internal val DefaultMediaColors = MediaColors(
    top = Color(0xFF4C3535),
    bottom = Color(0xFF1E1515),
    waves = listOf(Color(0xFFEBEBF5), Color(0xFFAEB0D9), Color(0xFFE8E3DF)),
)

/**
 * Card della musica (misurata sul blocco vero, 10/12/2026): fondo a sfumatura verticale scura
 * col tono della copertina, copertina tonda, "titolo • artista" che scorre con i bordi sfumati,
 * indietro/pausa/avanti, e un'onda colorata in basso mentre la musica suona.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCard(
    track: NowPlaying,
    dims: NowBarDims,
    palette: NowBarPalette,
    contentAlpha: Float,
    onClick: () -> Unit,
) {
    val colors by produceState(DefaultMediaColors, track.art) {
        value = track.art?.let { art -> withContext(Dispatchers.Default) { mediaColors(art) } } ?: DefaultMediaColors
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(colors.top, colors.bottom)))
            .border(dims.stroke, palette.stroke, CircleShape)
            .clickable(onClick = onClick),
    ) {
        if (contentAlpha <= 0.01f) return@Box
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = contentAlpha }) {
            if (track.isPlaying) {
                MediaWave(
                    colors = colors.waves,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = dims.albumStart + dims.albumSize / 2 - 2.dp)
                        .size(dims.waveWidth, dims.waveHeight),
                )
            }
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(dims.albumStart))
                AlbumArt(track, palette, Modifier.size(dims.albumSize).clip(CircleShape))
                Column(
                    modifier = Modifier
                        .padding(start = dims.mediaColumnStart)
                        .width(dims.mediaColumnWidth)
                        .fillMaxSize(),
                ) {
                    Spacer(Modifier.height(dims.titleTop))
                    val title = listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" • ")
                        .ifBlank { track.appName }
                    val titleStyle = TextStyle(
                        color = palette.mediaText,
                        fontSize = dpToSp(dims.titleSize),
                        fontFamily = oneUiSans(600),
                    )
                    // Come sul blocco vero: se il titolo entra resta fermo e senza sfumature, altrimenti
                    // scorre con i bordi sfumati.
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(dims.titleHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        val measurer = rememberTextMeasurer()
                        val fits = remember(title, titleStyle, constraints.maxWidth) {
                            measurer.measure(title, titleStyle, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
                        }
                        Text(
                            text = title,
                            style = titleStyle,
                            maxLines = 1,
                            softWrap = false,
                            modifier = if (fits) Modifier else Modifier
                                .fadingEdges()
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    animationMode = MarqueeAnimationMode.Immediately,
                                    repeatDelayMillis = 1500,
                                    initialDelayMillis = 1500,
                                    // Sul blocco vero tra la fine e la ripetizione c'è poco spazio.
                                    spacing = MarqueeSpacing(dims.titleHeight),
                                ),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(dims.buttonGap, Alignment.CenterHorizontally),
                    ) {
                        MediaButton(Icons.Rounded.SkipPrevious, dims.buttonSize, palette.mediaText, track.canSkipPrevious) {
                            MediaRepository.previous()
                        }
                        MediaButton(
                            if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            dims.buttonSize,
                            palette.mediaText,
                            true,
                            MediaRepository::playPause,
                        )
                        MediaButton(Icons.Rounded.SkipNext, dims.buttonSize, palette.mediaText, track.canSkipNext) {
                            MediaRepository.next()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumArt(track: NowPlaying, palette: NowBarPalette, modifier: Modifier) {
    val art = track.art
    if (art != null) {
        // One UI adatta l'immagine dentro il cerchio su fondo nero (le miniature 16:9 hanno bande nere).
        val image = remember(art) { art.asImageBitmap() }
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier.background(Color.Black),
        )
    } else {
        Box(modifier.background(palette.noArt), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White)
        }
    }
}

@Composable
private fun MediaButton(icon: ImageVector, size: Dp, tint: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(size * 0.9f),
        )
    }
}

/**
 * L'onda in basso alla card mentre la musica suona (`MediaLightingView` di One UI): tre creste
 * semitrasparenti dei colori della copertina che si muovono piano. Ricostruita a occhio.
 */
@Composable
internal fun MediaWave(colors: List<Color>, modifier: Modifier, alpha: Float = 0.8f) {
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        colors.forEachIndexed { i, color ->
            val path = Path()
            path.moveTo(0f, h)
            val steps = 64
            val dir = if (i % 2 == 0) 1f else -1f
            for (s in 0..steps) {
                val x = w * s / steps
                val t = s.toFloat() / steps
                // Inviluppo: nullo ai bordi, pieno al centro; creste strette che scorrono (2–3 per onda).
                val env = sin(PI * t).toFloat()
                val a = sin(2 * PI * (t * (1.6f + 0.45f * i) + dir * phase + i * 0.37f)).toFloat()
                val crest = max(0f, a)
                path.lineTo(x, h - h * env * (0.15f + 0.85f * crest))
            }
            path.lineTo(w, h)
            path.close()
            drawPath(path, color.copy(alpha = alpha))
        }
    }
}

/**
 * Colori della card della musica dalla copertina. One UI li prende da `WallpaperColors` della
 * copertina e da uno schema di colori di System UI che un'app non può chiamare: qui la tinta del
 * colore principale, portata a L* 25 (in alto) e moltiplicata per 0,4 (in basso), come misurato.
 */
/**
 * Colori già calcolati, per contenuto della copertina: la sessione multimediale consegna una bitmap
 * nuova a ogni aggiornamento (pausa, notifica, metadati), anche con la stessa copertina, e la card e
 * la sua versione espansa li chiedevano ognuna per sé. `WallpaperColors.fromBitmap` costa centinaia di ms.
 */
private class ArtKey(val width: Int, val height: Int, val hash: Long)
private val mediaColorsCache = ArrayList<Pair<ArtKey, MediaColors>>()
private const val MEDIA_COLORS_CACHE_SIZE = 8

private fun artKey(art: Bitmap): ArtKey {
    // Le bitmap HARDWARE non permettono di leggere i pixel.
    val readable = if (art.config == Bitmap.Config.HARDWARE) art.copy(Bitmap.Config.ARGB_8888, false) else art
    val px = IntArray(art.width * art.height)
    readable.getPixels(px, 0, art.width, 0, 0, art.width, art.height)
    var h = -0x340d631b7bdddcdbL // FNV-1a a 64 bit
    for (c in px) {
        h = (h xor c.toLong()) * 0x100000001b3L
    }
    return ArtKey(art.width, art.height, h)
}

/** Colori della card per [art], calcolati una volta per copertina (vedi [mediaColorsCache]). */
internal fun mediaColors(art: Bitmap): MediaColors {
    val key = artKey(art)
    // Si calcola tenendo il lucchetto: card ed espansa chiedono la stessa copertina nello stesso istante.
    synchronized(mediaColorsCache) {
        mediaColorsCache.firstOrNull { (k, _) -> k.width == key.width && k.height == key.height && k.hash == key.hash }
            ?.let { return it.second }
        val colors = computeMediaColors(art)
        mediaColorsCache.add(0, key to colors)
        while (mediaColorsCache.size > MEDIA_COLORS_CACHE_SIZE) mediaColorsCache.removeAt(mediaColorsCache.lastIndex)
        return colors
    }
}

private fun computeMediaColors(art: Bitmap): MediaColors = try {
    val wc = WallpaperColors.fromBitmap(art)
    val primary = wc.primaryColor.toArgb()
    val lab = DoubleArray(3)
    ColorUtils.colorToLAB(primary, lab)
    val chroma = kotlin.math.hypot(lab[1], lab[2])
    val k = if (chroma > 1e-3) min(1.0, MediaChromaMax / chroma) else 0.0
    val top = ColorUtils.LABToColor(MediaTopL, lab[1] * k, lab[2] * k)
    val bottom = scaleRgb(top, MediaBottomFactor)
    val sources = listOfNotNull(wc.primaryColor, wc.secondaryColor, wc.tertiaryColor).map { it.toArgb() }
    // L'onda ha il colore principale di `WallpaperColors`: è lo stesso che One UI scrive nel log come
    // `bgColorPrimary` (copertina di "Musica": nostro #B41F11, suo #B82616), schiarito.
    // Le creste mescolano tinte vicine (arancio, giallo e rosa per una copertina beige): ±25°.
    val waves = listOf(0.0, 25.0, -25.0).map { light(primary, it) }
    Log.i(
        TAG,
        "Colori della copertina: principale #${hex(primary)} (L* %.1f, C %.1f) → card #${hex(top)}→#${hex(bottom)}"
            .format(lab[0], chroma),
    )
    val accent = accent(primary)
    MediaColors(
        Color(top),
        Color(bottom),
        waves.map { Color(it) },
        Color(accent),
        Color(primary),
        listOf(0.0, 25.0, -25.0).map { Color(light(accent, it)) },
    )
} catch (e: Exception) {
    Log.w(TAG, "Colori della copertina non calcolabili", e)
    DefaultMediaColors
}

/**
 * Misurati sul blocco vero (10/12/2026): copertina bianca e nera calda → card #4C3535 (L* 24,8, C 11);
 * copertina rossa (#EC0816) → #3B2C2C (L* 19,7, C 7,7). In basso il colore è circa la metà.
 */
private const val MediaTopL = 22.0
private const val MediaChromaMax = 9.0
private const val MediaBottomFactor = 0.45f

private fun light(argb: Int, hueShift: Double = 0.0): Int {
    val lab = DoubleArray(3)
    ColorUtils.colorToLAB(argb, lab)
    if (hueShift != 0.0) {
        val r = Math.toRadians(hueShift)
        val a = lab[1] * kotlin.math.cos(r) - lab[2] * kotlin.math.sin(r)
        val b = lab[1] * kotlin.math.sin(r) + lab[2] * kotlin.math.cos(r)
        lab[1] = a
        lab[2] = b
    }
    val c = kotlin.math.hypot(lab[1], lab[2])
    // Sul blocco vero (mediane dei pixel dell'onda): copertina rossa → L* 73, C 43; beige (C 35) →
    // L* 87, C 34 con punte a C 73; grigia → quasi bianca. Croma aumentata del 50%, fino a 70.
    val k = if (c > 1e-3) min(1.5, 70.0 / c) else 0.0
    return ColorUtils.LABToColor(84.0, lab[1] * k, lab[2] * k)
}

/**
 * Colore acceso della barra di avanzamento della musica espansa. One UI lo ricava dal colore
 * principale con uno schema di System UI non leggibile; sul blocco vero (HSV):
 * principale #C6291C (4°, 0,86, 0,78) → #EA4147 (358°, 0,72, 0,92);
 * principale #9D5231 (18°, 0,69, 0,62) → #E52E00 (12°, 1,0, 0,90);
 * copertina gialla → #FDE52F (53°, 0,81, 0,99). Regola: tinta −6°, saturazione 0,86, luminosità 0,92.
 */
private fun accent(argb: Int): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    if (hsv[1] < 0.12f) return 0xFFE8E8F0.toInt()
    hsv[0] = (hsv[0] - 6f + 360f) % 360f
    hsv[1] = 0.86f
    hsv[2] = 0.92f
    return android.graphics.Color.HSVToColor(hsv)
}

private fun scaleRgb(argb: Int, f: Float): Int {
    val r = ((argb shr 16 and 0xFF) * f).toInt()
    val g = ((argb shr 8 and 0xFF) * f).toInt()
    val b = ((argb and 0xFF) * f).toInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun hex(argb: Int) = "%06X".format(argb and 0xFFFFFF)

// ---------------------------------------------------------------- attività in corso

/**
 * Card di un'attività in corso. Se l'app fornisce il layout per la FlexWindow
 * (`subScreenNowbarRemoteView`) lo usiamo tale e quale: è lo stesso che mostra One UI. Altrimenti
 * il modello predefinito di One UI (`sub_launcher_nowbar_ongoing_default_content`): icona in un
 * cerchio col colore dell'app, testi (o solo il cronometro, a 17,5 sp) e a destra le azioni principali.
 *
 * Misurata sul blocco vero con un timer (10/12/2026): fondo #242422 con un alone del colore
 * dell'app al 40% centrato sull'icona, svanito a ~160 px in orizzontale e più largo in verticale.
 */
@Composable
private fun OngoingCardView(
    card: OngoingCard,
    dims: NowBarDims,
    palette: NowBarPalette,
    contentAlpha: Float,
    onClick: () -> Unit,
) {
    val background = card.background?.let { Color(it) } ?: palette.ongoingBackground
    // Sulla card della chiamata l'alone vero è il `color` della notifica schiarito verso il bianco e
    // un po' più intenso (misurato sul verde dell'app Telefono, #11A85F, in due scatti).
    val glow = card.glow?.let {
        Color(if (card.isCallCard) ColorUtils.blendARGB(it, android.graphics.Color.WHITE, CallGlowWhite) else it)
    }
    val glowAlpha = if (card.isCallCard) CallGlowAlpha else OngoingGlowAlpha
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(background)
            .drawBehind {
                if (glow == null) return@drawBehind
                val center = Offset(dims.padSide.toPx() + dims.iconBg.toPx() / 2, size.height / 2)
                val radius = OngoingGlowRadius.toPx()
                scale(1f, OngoingGlowStretchY, pivot = center) {
                    drawCircle(
                        Brush.radialGradient(listOf(glow.copy(alpha = glowAlpha), glow.copy(alpha = 0f)), center, radius),
                        radius,
                        center,
                    )
                }
            }
            .border(dims.stroke, palette.stroke, CircleShape)
            .clickable(onClick = onClick),
    ) {
        if (contentAlpha <= 0.01f) return@Box
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = contentAlpha }) {
            // La card della chiamata usa solo il layout per la FlexWindow (`getOngoingNowbarViewOnSubScreen`).
            val remote = if (card.isCallCard) card.subScreenView else card.subScreenView ?: card.nowBarView
            if (remote != null && RemoteCard(remote, Modifier.fillMaxSize().padding(horizontal = dims.padSide))) return@Box
            if (card.isCallCard) {
                CallCardContent(card, dims, palette)
                return@Box
            }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = dims.padSide),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OngoingIcon(card, dims, palette)
                Spacer(Modifier.width(dims.iconMarginEnd))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    when {
                        // Cronometro dell'app (timer): sul blocco vero c'è solo lui, grande.
                        card.chronometerView != null &&
                            RemoteChronometer(card.chronometerView, dims.chronometerSimple, palette.mainText) -> Unit
                        card.chronometerBase != null -> Text(
                            text = chronometerText(card.chronometerBase, card.chronometerCountDown),
                            style = TextStyle(color = palette.mainText, fontSize = dims.chronometerSimple.sp, fontFamily = oneUiSans(600)),
                            maxLines = 1,
                        )
                        else -> {
                            card.primary?.let {
                                Text(
                                    text = it.toString(),
                                    style = TextStyle(color = palette.mainText, fontSize = dims.mainText.sp, fontFamily = oneUiSans(600)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            card.secondary?.let {
                                Text(
                                    text = it.toString(),
                                    style = TextStyle(color = palette.subText, fontSize = dims.subText.sp, fontFamily = oneUiSans(400)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (card.progressMax > 0 && !card.progressIndeterminate) {
                        val p = (card.progress.toFloat() / card.progressMax).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .padding(top = 3.dp, end = 6.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(palette.subText.copy(alpha = 0.3f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(p)
                                    .height(3.dp)
                                    .background(palette.mainText),
                            )
                        }
                    }
                }
                card.actions.forEach { action -> OngoingAction(action, dims, palette) }
            }
        }
    }
}

/**
 * Contenuto della card di una chiamata in arrivo o in corso, come `sub_launcher_nowbar_call_layout`
 * e `SubLauncherNowBarCallCardView.R` del sublauncher:
 * - icona come le altre attività (cerchio col `color` della notifica, o l'icona dell'app);
 * - in alto il nome (`nowbarPrimaryInfo`, `primaryInfo` o il titolo), 14 sp semigrassetto, su una
 *   riga che scorre una volta dopo 1 s se non entra;
 * - sotto, per la chiamata in corso, il cronometro dal `when` della notifica, nel colore e nella
 *   dimensione del testo secondario, e a 6 dp il testo secondario solo con
 *   `nowbarCallChronometerWithText`; altrimenti (chiamata in arrivo) solo il testo secondario.
 * Niente tasti.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallCardContent(card: OngoingCard, dims: NowBarDims, palette: NowBarPalette) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = dims.padSide),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OngoingIcon(card, dims, palette)
        Spacer(Modifier.width(dims.iconMarginEnd))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            card.primary?.toString()?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = TextStyle(color = palette.mainText, fontSize = dims.mainText.sp, fontFamily = oneUiSans(600)),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .offset(y = CallNameShift)
                        .basicMarquee(iterations = 1, initialDelayMillis = 1000),
                )
            }
            val base = card.chronometerBase
            val secondary = card.secondary?.toString()?.takeIf { it.isNotBlank() }
                ?.takeIf { base == null || card.callChronometerWithText }
            if (base != null || secondary != null) {
                val subStyle = TextStyle(color = palette.subText, fontSize = dims.subText.sp, fontFamily = oneUiSans(400))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (base != null) {
                        Text(
                            text = chronometerText(base, countDown = false),
                            style = subStyle,
                            maxLines = 1,
                            modifier = Modifier.padding(end = CallChronometerGap),
                        )
                    }
                    secondary?.let {
                        Text(text = it, style = subStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Tra cronometro e testo secondario della chiamata: `now_bar_card_item_sub_text_margin`. */
private val CallChronometerGap = 6.dp

/** Sul blocco vero il nome sta 2 px più in alto che con i nostri testi impilati. */
private val CallNameShift = (-0.85).dp

/** Alone delle attività: opacità al centro (timer). */
private const val OngoingGlowAlpha = 0.4f

/** Alone della chiamata: `color` della notifica mescolato al 15% col bianco, opacità 0,44. */
private const val CallGlowWhite = 0.15f
private const val CallGlowAlpha = 0.44f

/** Alone del colore dell'app attorno all'icona: raggio orizzontale e allungamento verticale. */
private val OngoingGlowRadius = 67.dp
private const val OngoingGlowStretchY = 1.8f

/** Azione principale (per il timer: pausa), icona dell'app colorata come il testo, senza sfondo. */
@Composable
private fun OngoingAction(action: android.app.Notification.Action, dims: NowBarDims, palette: NowBarPalette) {
    val context = LocalContext.current
    val drawable = remember(action) {
        try {
            action.getIcon()?.loadDrawable(context)
        } catch (e: Exception) {
            null
        }
    } ?: return
    val tint = palette.mainText.toArgb()
    Box(
        modifier = Modifier
            .padding(start = dims.actionMarginStart)
            .size(dims.actionSize)
            .clickable {
                try {
                    action.actionIntent?.send()
                } catch (e: Exception) {
                    Log.w(TAG, "Azione ${action.title} non eseguibile", e)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
            drawable.setTint(tint)
            drawable.draw(drawContext.canvas.nativeCanvas)
        }
    }
}

/**
 * Il cronometro fornito dall'app come `RemoteViews`: lo applichiamo (conta da solo, anche in pausa
 * resta fermo come nell'app) e ne uniformiamo il testo allo stile della Now Bar.
 * Restituisce false se il layout non si applica.
 */
@Composable
internal fun RemoteChronometer(views: RemoteViews, sizeSp: Float, color: Color, weight: Int = 600): Boolean {
    val context = LocalContext.current
    val ok = remember(views) {
        try {
            views.apply(context, FrameLayout(context)) != null
        } catch (e: Exception) {
            Log.w(TAG, "Cronometro di ${views.`package`} non applicabile", e)
            false
        }
    }
    if (!ok) return false
    val typeface = remember(weight) { oneUiSansTypeface(weight) }
    AndroidView(
        factory = { FrameLayout(it) },
        update = { frame ->
            try {
                frame.removeAllViews()
                val view = views.apply(frame.context, frame)
                restyleTexts(view, sizeSp, color.toArgb(), typeface)
                frame.addView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Cronometro di ${views.`package`} non applicabile", e)
            }
        },
    )
    return true
}

private fun restyleTexts(view: android.view.View, sizeSp: Float, color: Int, typeface: Typeface?) {
    when (view) {
        is android.widget.TextView -> {
            view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sizeSp)
            view.setTextColor(color)
            if (typeface != null) view.typeface = typeface
            view.includeFontPadding = false
            view.isSingleLine = true
        }
        is android.view.ViewGroup -> for (i in 0 until view.childCount) restyleTexts(view.getChildAt(i), sizeSp, color, typeface)
    }
}

@Composable
private fun OngoingIcon(card: OngoingCard, dims: NowBarDims, palette: NowBarPalette) {
    val context = LocalContext.current
    val background = card.iconBackground
    if (card.appIcon) {
        // One UI mostra l'icona dell'app, rotonda, al posto del cerchio (regola in OngoingCard.appIcon).
        val appIcon = remember(card.packageName) {
            try {
                context.packageManager.getApplicationIcon(card.packageName)
            } catch (e: Exception) {
                null
            }
        }
        if (appIcon != null) {
            Canvas(Modifier.size(dims.iconBg).clip(CircleShape)) {
                appIcon.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                appIcon.draw(drawContext.canvas.nativeCanvas)
            }
            return
        }
    }
    val icon = rememberCardIcon(card)
    val bg = Color(background)
    Box(
        modifier = Modifier
            .size(dims.iconBg)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) CardIconCanvas(icon, Modifier.size(dims.icon))
    }
}

/** L'icona piccola di una card e se va tinta di bianco ([GrayscaleIcon]). */
internal class CardIcon(val drawable: android.graphics.drawable.Drawable, val tinted: Boolean)

/**
 * L'icona piccola della card (`nowbarIcon` o l'icona della notifica, anche come bitmap). Il sublauncher
 * (`aod.fn5.s`) la tinge di bianco (`SRC_ATOP`) solo se `ContrastColorUtil.isGrayscaleIcon`, la stessa
 * regola della barra di stato; altrimenti resta con i suoi colori.
 */
@Composable
internal fun rememberCardIcon(card: OngoingCard): CardIcon? {
    val context = LocalContext.current
    return remember(card.icon, card.iconBitmap) {
        val drawable = card.iconBitmap?.let { android.graphics.drawable.BitmapDrawable(context.resources, it) }
            ?: try {
                card.icon?.loadDrawable(context)
            } catch (e: Exception) {
                null
            }
        drawable?.let { CardIcon(it, com.homefilp.media.GrayscaleIcon.isGrayscaleIcon(it)) }
    }
}

@Composable
internal fun CardIconCanvas(icon: CardIcon, modifier: Modifier) {
    Canvas(modifier) {
        val d = icon.drawable
        d.setBounds(0, 0, size.width.toInt(), size.height.toInt())
        if (icon.tinted) d.setTint(android.graphics.Color.WHITE) else d.setTintList(null)
        d.draw(drawContext.canvas.nativeCanvas)
    }
}

/** Applica il layout dell'app; restituisce false (e non disegna nulla) se non si riesce. */
@Composable
private fun RemoteCard(views: RemoteViews, modifier: Modifier): Boolean {
    val context = LocalContext.current
    val ok = remember(views) {
        try {
            views.apply(context, FrameLayout(context)) != null
        } catch (e: Exception) {
            Log.w(TAG, "Layout della Now Bar di ${views.`package`} non applicabile", e)
            false
        }
    }
    if (!ok) return false
    AndroidView(
        factory = { FrameLayout(it) },
        update = { frame ->
            try {
                frame.removeAllViews()
                frame.addView(views.apply(frame.context, frame))
            } catch (e: Exception) {
                Log.w(TAG, "Layout della Now Bar di ${views.`package`} non applicabile", e)
            }
        },
        modifier = modifier,
    )
    return true
}

/** Testo del cronometro, come `Chronometer` di Android (`DateUtils.formatElapsedTime`): MM:SS o H:MM:SS. */
@Composable
internal fun chronometerText(base: Long, countDown: Boolean): String {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(base, lifecycle) {
        // Solo mentre la schermata è visibile; alla ricomparsa riparte subito.
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000 - now % 1000)
            }
        }
    }
    val seconds = (if (countDown) base - now else now - base).coerceAtLeast(0) / 1000
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

// ---------------------------------------------------------------- utilità

/** Sfuma i bordi sinistro e destro del contenuto (il titolo che scorre). */
private fun Modifier.fadingEdges(fraction: Float = 0.12f): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                fraction to Color.Black,
                1f - fraction to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** Il sublauncher usa dimensioni del testo in dp (non sp): non seguono la dimensione dei caratteri. */
@Composable
internal fun dpToSp(dpValue: Float): TextUnit = with(LocalDensity.current) { dpValue.dp.toSp() }

private val fontCache = HashMap<Int, FontFamily>()

private fun oneUiSansTypeface(weight: Int): Typeface? = try {
    Typeface.Builder(File(LockTypefaces.DATE_FILE)).setFontVariationSettings("'wght' $weight").build()
} catch (e: Exception) {
    null
}

/** One UI Sans di sistema al peso indicato (come `fontFamily="sec"` dei layout di One UI). */
internal fun oneUiSans(weight: Int): FontFamily = synchronized(fontCache) {
    fontCache.getOrPut(weight) {
        try {
            FontFamily(
                Typeface.Builder(File(LockTypefaces.DATE_FILE))
                    .setFontVariationSettings("'wght' $weight")
                    .build(),
            )
        } catch (e: Exception) {
            FontFamily.Default
        }
    }
}
