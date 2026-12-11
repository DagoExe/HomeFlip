package com.homefilp.ui

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.graphics.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.homefilp.media.MediaRepository
import com.homefilp.media.NowBarRepository
import com.homefilp.media.NowPlaying
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

/** Dimensioni della FlexWindow e area delle fotocamere, in pixel del display. */
data class CoverGeometry(val widthPx: Int, val heightPx: Int, val cutout: Rect?)

/** Spazio libero in basso accanto alle fotocamere, dove va la Now Bar. */
private data class NowBarSlot(val bandHeight: Dp, val alignLeft: Boolean, val width: Dp)


@Composable
fun CoverScreen(
    geometry: CoverGeometry,
    onDismiss: () -> Unit,
    onCameraLaunch: () -> Unit,
    onWeatherClick: () -> Unit,
    onDoubleTap: () -> Unit,
    onPullDown: () -> Unit,
    onOpenAppTray: () -> Unit,
    /** Scorrimento in su con pausa prima di rilasciare: app recenti. */
    onOpenRecents: () -> Unit,
    /** Apre l'app di un'attività in corso della Now Bar sulla FlexWindow. */
    onOpenIntent: (android.app.PendingIntent) -> Unit,
    /** Cambia quando la schermata va in secondo piano: i contenuti tornano al loro posto. */
    resetKey: Int,
    /** Cresce a ogni sblocco: lucchetto che si apre e leggero respiro dei contenuti. */
    unlockKey: Int = 0,
    /** Il lucchetto nella barra di stato: chiuso alla comparsa dopo lo sblocco, poi si apre. */
    padlock: UnlockPadlockState = UnlockPadlockState.Hidden,
    onPadlockDone: () -> Unit = {},
) {
    val playing by MediaRepository.nowPlaying.collectAsState()
    // Come One UI, la musica in pausa sparisce dalla Now Bar dopo un minuto.
    val nowPlaying by produceState(playing, playing) {
        val track = playing
        value = track?.takeIf { it.visibleAt() }
        if (track != null && !track.isPlaying && track.pausedAt != 0L && value != null) {
            delay(track.pausedAt + NowPlaying.PAUSED_VISIBLE_MS - android.os.SystemClock.elapsedRealtime())
            value = null
        }
    }
    val ongoing by NowBarRepository.cards.collectAsState()
    var musicExpanded by remember { mutableStateOf(false) }
    // Attività in corso espansa (chiave della notifica): sul blocco vero il tocco espande la card.
    var expandedKey by remember { mutableStateOf<String?>(null) }
    val expandedCard = ongoing.firstOrNull { it.key == expandedKey }
    LaunchedEffect(expandedKey, expandedCard) { if (expandedKey != null && expandedCard == null) expandedKey = null }
    LaunchedEffect(resetKey) {
        musicExpanded = false
        expandedKey = null
    }
    // Con una card espansa gli scorrimenti e il doppio tocco della schermata non valgono.
    val overlayOpen = musicExpanded || expandedCard != null
    val overlayNow by rememberUpdatedState(overlayOpen)
    androidx.activity.compose.BackHandler(enabled = overlayOpen) {
        musicExpanded = false
        expandedKey = null
    }
    val expandedAlpha by animateFloatAsState(if (expandedCard != null) 1f else 0f, tween(300), label = "expanded")
    val context = androidx.compose.ui.platform.LocalContext.current
    val blurredForCards by produceState<ImageBitmap?>(null, resetKey) {
        value = withContext(Dispatchers.Default) { CoverWallpaper.loadBlurred(context) }
    }
    val density = LocalDensity.current
    val slot = remember(geometry, density) { nowBarSlot(geometry, density) }

    // Scorrimento in qualsiasi direzione, come sul blocco vero: i contenuti si ingrandiscono
    // verso il centro (fino a +8,5%) e svaniscono man mano che il dito si allontana; sotto la
    // soglia tornano al loro posto, oltre la soglia la schermata si chiude.
    val progress = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    // Scorrendo in su i contenuti salgono e svaniscono seguendo il dito, come i widget quando
    // si apre l'elenco app; al rilascio si apre l'elenco vero di One UI, che compare in dissolvenza.
    val tray = remember { Animatable(0f) }
    val trayNow = remember { floatArrayOf(0f) }
    // Pausa durante lo scorrimento in su (pronti per le recenti): i contenuti si rimpiccioliscono.
    val recentsScale = remember { Animatable(1f) }
    fun setTray(value: Float) {
        trayNow[0] = value.coerceIn(0f, 1f)
        scope.launch { tray.animateTo(trayNow[0], TrayFollowSpring) }
    }
    LaunchedEffect(resetKey) {
        trayNow[0] = 0f
        tray.snapTo(0f)
        recentsScale.snapTo(1f)
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Respiro allo sblocco: i contenuti si ingrandiscono appena (+3%) e tornano al loro posto.
    // Soglia fine, anche sulla molla (che altrimenti usa la sua, 0,01): si fermava a un 1% di scala, con uno scatto visibile.
    val breath = remember { Animatable(1f, visibilityThreshold = 0.0005f) }
    LaunchedEffect(unlockKey) {
        if (unlockKey == 0) return@LaunchedEffect
        breath.snapTo(1f)
        breath.animateTo(UnlockBreathScale, tween(UnlockBreathUpMs, easing = FastOutSlowInEasing))
        breath.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 180f, visibilityThreshold = 0.0005f))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (trayNow[0] > 0f || overlayNow) return@awaitEachGesture
                    val start = down.position
                    // Se un figlio (la fotocamera) consuma il trascinamento, qui si annulla.
                    val slop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    val first = slop.position - start
                    if (start.y < PullDownEdgePx && first.y > abs(first.x)) {
                        onPullDown()
                        drag(slop.id) { it.consume() }
                        return@awaitEachGesture
                    }
                    val tracker = VelocityTracker()
                    tracker.addPosition(slop.uptimeMillis, slop.position)
                    if (first.y < -abs(first.x)) {
                        // In su: i contenuti svaniscono seguendo il dito (spariti dopo 260 px).
                        setTray((start.y - slop.position.y) / TrayOpenDistancePx)
                        // Se il dito si ferma per un attimo prima di rilasciare, si aprono le app
                        // recenti (come "scorri e tieni premuto" del sistema); se riparte, si torna
                        // all'elenco app.
                        var recents = false
                        var anchor = slop.position
                        var pauseJob: kotlinx.coroutines.Job? = null
                        fun armPause() {
                            pauseJob?.cancel()
                            pauseJob = scope.launch {
                                delay(RecentsPauseMs)
                                if (trayNow[0] * TrayOpenDistancePx >= RecentsMinRisePx) {
                                    recents = true
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    recentsScale.animateTo(RecentsScale, tween(180, easing = FastOutSlowInEasing))
                                }
                            }
                        }
                        armPause()
                        drag(slop.id) { change ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            setTray((start.y - change.position.y) / TrayOpenDistancePx)
                            if ((change.position - anchor).getDistance() > RecentsStillPx) {
                                anchor = change.position
                                if (recents) {
                                    recents = false
                                    scope.launch { recentsScale.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
                                }
                                armPause()
                            }
                        }
                        pauseJob?.cancel()
                        if (recents && trayNow[0] * TrayOpenDistancePx >= RecentsMinRisePx) {
                            onOpenRecents()
                            trayNow[0] = 1f
                            scope.launch {
                                tray.animateTo(1f, tween(TrayFadeOutMs))
                                delay(TrayFallbackMs)
                                trayNow[0] = 0f
                                recentsScale.snapTo(1f)
                                tray.animateTo(0f, tween(TrayFadeOutMs))
                            }
                            return@awaitEachGesture
                        }
                        if (recentsScale.value != 1f) scope.launch { recentsScale.animateTo(1f, tween(180)) }
                        val vy = tracker.calculateVelocity().y
                        val open = trayNow[0] > 0.35f || (vy < -TraySettleSpeedPx && trayNow[0] > 0.05f)
                        if (open) {
                            onOpenAppTray()
                            trayNow[0] = 1f
                            scope.launch {
                                tray.animateTo(1f, tween(TrayFadeOutMs))
                                // Se l'elenco non è comparso (la schermata è ancora qui), torniamo.
                                delay(TrayFallbackMs)
                                trayNow[0] = 0f
                                tray.animateTo(0f, tween(TrayFadeOutMs))
                            }
                        } else {
                            trayNow[0] = 0f
                            scope.launch { tray.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) }
                        }
                        return@awaitEachGesture
                    }
                    scope.launch { pop.animateTo(0.75f, tween(40)) }
                    var distance = first.getDistance()
                    scope.launch { progress.snapTo((distance / FadeDistancePx).coerceIn(0f, 1f)) }
                    drag(slop.id) { change ->
                        change.consume()
                        tracker.addPosition(change.uptimeMillis, change.position)
                        distance = (change.position - start).getDistance()
                        scope.launch { progress.snapTo((distance / FadeDistancePx).coerceIn(0f, 1f)) }
                    }
                    val velocity = tracker.calculateVelocity()
                    val speed = hypot(velocity.x, velocity.y)
                    if (distance > DismissDistancePx || (speed > DismissSpeedPx && distance > 60f)) {
                        scope.launch {
                            progress.animateTo(1f, tween(150))
                            onDismiss()
                        }
                    } else {
                        // Sul blocco vero i contenuti tornano all'80% in ~120 ms e al 100% in ~450 ms.
                        scope.launch { pop.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
                        scope.launch { progress.animateTo(0f, tween(150, easing = LinearOutSlowInEasing)) }
                    }
                }
            }
            // Doppio tocco su una zona vuota: spegne lo schermo.
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (trayNow[0] == 0f && !overlayNow) onDoubleTap() }) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    val s = (1f + 0.085f * p) * breath.value * recentsScale.value
                    scaleX = s
                    scaleY = s
                    // Verso l'elenco app i contenuti salgono un po' e svaniscono.
                    val t = tray.value
                    translationY = -TrayContentRisePx * t
                    alpha = pop.value * (1f - p).pow(1.6f) * (1f - t)
                },
        ) {
            LockReplica(
                onCameraLaunch = onCameraLaunch,
                onWeatherClick = onWeatherClick,
                unlockKey = unlockKey,
                padlock = padlock,
                onPadlockDone = onPadlockDone,
                shortcutAlpha = 1f - expandedAlpha,
            )

            val entries = remember(nowPlaying, ongoing) {
                // Le attività nell'ordine della tendina; la musica davanti se è comparsa dopo tutte
                // (sul blocco vero una sessione nuova passa davanti al timer), altrimenti dietro.
                val cards = ongoing.map { NowBarEntry.Ongoing(it) }
                val media = nowPlaying?.let { NowBarEntry.Media(it) }
                when {
                    media == null -> cards
                    ongoing.all { it.addedAt < media.track.addedAt } -> listOf(media) + cards
                    else -> cards + media
                }
            }
            NowBar(
                entries = entries,
                onMediaClick = { musicExpanded = true },
                // Il tocco sulla card della chiamata non la espande: apre la schermata della chiamata
                // sulla FlexWindow, come sul blocco vero (verificato l'11/12/2026).
                onOngoingClick = { card ->
                    if (card.isCallCard) card.intent?.let(onOpenIntent) else expandedKey = card.key
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer { alpha = 1f - expandedAlpha },
            )
        }

        // Card espansa di un'attività in corso: sopra la zona delle fotocamere; un tocco fuori la richiude.
        AnimatedVisibility(
            visible = expandedCard != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(350, easing = FastOutSlowInEasing), initialScale = 0.5f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)),
            exit = fadeOut(tween(200)) + scaleOut(tween(300), targetScale = 0.5f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)),
        ) {
            var shown by remember { mutableStateOf(expandedCard) }
            if (expandedCard != null) shown = expandedCard
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { expandedKey = null },
                    ),
            ) {
                shown?.let { card ->
                    OngoingExpanded(
                        card = card,
                        blurred = blurredForCards,
                        onOpen = {
                            card.intent?.let(onOpenIntent)
                            expandedKey = null
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = OngoingExpandedSide, end = OngoingExpandedSide, bottom = OngoingExpandedBottom),
                    )
                }
            }
        }

        // Musica espansa a tutto schermo.
        AnimatedVisibility(
            visible = musicExpanded && nowPlaying != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(350, easing = FastOutSlowInEasing), initialScale = 0.3f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.15f, 0.9f)),
            exit = fadeOut(tween(200)) + scaleOut(tween(300), targetScale = 0.3f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.15f, 0.9f)),
        ) {
            var shown by remember { mutableStateOf(nowPlaying) }
            if (nowPlaying != null) shown = nowPlaying
            shown?.let { track ->
                MediaExpanded(
                    track = track,
                    onCollapse = { musicExpanded = false },
                    onOpen = {
                        track.contentIntent?.let(onOpenIntent)
                        musicExpanded = false
                    },
                )
            }
        }
    }
}

/** Misure dello scorrimento del blocco vero, in pixel dello schermo esterno. */
private const val FadeDistancePx = 205f
private const val DismissDistancePx = 330f
private const val DismissSpeedPx = 1200f
private const val PullDownEdgePx = 120f

/**
 * Verso l'elenco app, misurato sulla FlexWindow vera: i widget sono spariti dopo 260 px di dito,
 * salendo di 72 px; inseguono il dito con una molla senza rimbalzo (a metà dopo 250 ms con uno
 * scorrimento veloce). L'elenco di One UI compare poi in dissolvenza in ~200 ms.
 */
private const val TrayOpenDistancePx = 260f
private const val TrayContentRisePx = 72f
private const val TraySettleSpeedPx = 1000f
private const val TrayFadeOutMs = 150
private const val TrayFallbackMs = 1500L
/**
 * App recenti: il dito sale di almeno 40 px e poi resta fermo (entro 14 px, il tremolio di un
 * dito vero) per 300 ms prima di rilasciare. I contenuti si rimpiccioliscono all'88% come avviso.
 */
private const val RecentsMinRisePx = 40f
private const val RecentsStillPx = 14f
private const val RecentsPauseMs = 300L
private const val RecentsScale = 0.88f
/** Respiro allo sblocco: ingrandimento massimo e tempo per raggiungerlo. */
private const val UnlockBreathScale = 1.03f
private const val UnlockBreathUpMs = 170
private val TrayFollowSpring = androidx.compose.animation.core.spring<Float>(dampingRatio = 1f, stiffness = 120f)

private fun nowBarSlot(geometry: CoverGeometry, density: androidx.compose.ui.unit.Density): NowBarSlot =
    with(density) {
        val cut = geometry.cutout
        if (cut != null && cut.bottom >= geometry.heightPx - 4 && cut.top > geometry.heightPx / 2) {
            val freeLeft = cut.left
            val freeRight = geometry.widthPx - cut.right
            NowBarSlot(
                bandHeight = (geometry.heightPx - cut.top).toDp(),
                alignLeft = freeLeft >= freeRight,
                width = max(freeLeft, freeRight).toDp(),
            )
        } else {
            NowBarSlot(bandHeight = 80.dp, alignLeft = true, width = geometry.widthPx.toDp())
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MusicCard(track: NowPlaying, bottomBand: Dp, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = bottomBand),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF26262A))
                // Il tocco sulla card non deve chiuderla.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            track.art?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(40.dp)
                        .graphicsLayer { alpha = 0.45f },
                )
            }
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AlbumArt(track, Modifier.size(72.dp).clip(RoundedCornerShape(14.dp)))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(
                            text = track.title.ifBlank { track.appName },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                        Text(
                            text = track.artist,
                            color = Color.White.copy(alpha = 0.75f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.appName,
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundButton(Icons.Rounded.SkipPrevious, 52.dp) { MediaRepository.previous() }
                    RoundButton(
                        icon = if (track.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        size = 64.dp,
                        background = Color.White.copy(alpha = 0.18f),
                        onClick = MediaRepository::playPause,
                    )
                    RoundButton(Icons.Rounded.SkipNext, 52.dp) { MediaRepository.next() }
                }
            }
        }
    }
}

@Composable
private fun AlbumArt(track: NowPlaying, modifier: Modifier) {
    val art = track.art
    if (art != null) {
        Image(
            bitmap = art.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(modifier.background(Color(0xFF3A3A3F)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White)
        }
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector,
    size: Dp,
    background: Color = Color.Transparent,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
    }
}
