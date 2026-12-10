package com.homefilp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/*
 * Animazioni dei tocchi del blocco vero, misurate su registrazioni dello schermo esterno
 * (7/12/2026). Tutte le misure sono in pixel dello schermo esterno; nel DrawScope e nei
 * gesti le coordinate sono già in pixel.
 */

/**
 * Tocco su un widget: un cerchio bianco al 20% nasce dal punto toccato e copre il riquadro
 * in ~90 ms; al rilascio svanisce.
 */
@Composable
internal fun Modifier.widgetPress(onClick: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val radius = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    return this
        .drawWithContent {
            drawContent()
            if (alpha.value > 0f) drawCircle(Color.White.copy(alpha = alpha.value), radius.value, center)
        }
        .pointerInput(onClick) {
            detectTapGestures(
                onPress = { pos ->
                    center = pos
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val maxR = max(max(hypot(pos.x, pos.y), hypot(w - pos.x, pos.y)), max(hypot(pos.x, h - pos.y), hypot(w - pos.x, h - pos.y)))
                    val grow = scope.launch {
                        radius.snapTo(0f)
                        alpha.snapTo(0f)
                        launch { radius.animateTo(maxR, tween(90, easing = LinearOutSlowInEasing)) }
                        alpha.animateTo(0.2f, tween(60, easing = LinearEasing))
                    }
                    tryAwaitRelease()
                    scope.launch {
                        grow.join()
                        delay(80)
                        alpha.animateTo(0f, tween(220))
                    }
                },
                onTap = { onClick() },
            )
        }
}

/** Centro e raggio della scorciatoia della fotocamera (pixel dello schermo esterno). */
private val CameraCenter = Offset(832f, 755f)
private const val CameraRadius = 57f

/** Raggio massimo del cerchio di invito; oltre questa distanza il rilascio apre la Fotocamera. */
private const val HintRadius = 340f
private const val LaunchDistance = 290f

/**
 * Scorciatoia in basso a destra, come sul blocco vero:
 * - tocco: un cerchio bianco al 20% si allarga fino a 340 px in ~420 ms, poi svanisce
 *   restringendosi in ~110 ms (invita a trascinare);
 * - trascinamento: un secondo cerchio più chiaro segue il dito; rilasciando oltre 290 px
 *   dal centro i cerchi spariscono e si apre l'app.
 */
@Composable
internal fun CameraShortcut(
    /** Disegna lo sfondo del cerchio; riceve l'angolo in alto a sinistra del cerchio sullo schermo. */
    background: DrawScope.(left: Float, top: Float) -> Unit,
    onLaunch: () -> Unit,
    glyph: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var outerR by remember { mutableFloatStateOf(CameraRadius) }
    var outerA by remember { mutableFloatStateOf(0f) }
    var innerR by remember { mutableFloatStateOf(CameraRadius) }
    var innerA by remember { mutableFloatStateOf(0f) }
    var hintJob by remember { mutableStateOf<Job?>(null) }
    var fadeJob by remember { mutableStateOf<Job?>(null) }

    Canvas(Modifier.fillMaxSize()) {
        if (outerA > 0f) drawCircle(Color.White.copy(alpha = outerA), outerR, CameraCenter)
        // Dentro il cerchio del dito il bianco totale è ~60%: sopra quello esterno ne basta il 50%.
        if (innerA > 0f) drawCircle(Color.White.copy(alpha = innerA), innerR, CameraCenter)
    }
    Box(
        modifier = Modifier
            .offset(x = (CameraCenter.x - CameraRadius).px(), y = (CameraCenter.y - CameraRadius).px())
            .size((CameraRadius * 2).px())
            .clip(CircleShape)
            .drawBehind { background(CameraCenter.x - CameraRadius, CameraCenter.y - CameraRadius) }
            .pointerInput(onLaunch) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fadeJob?.cancel()
                    hintJob?.cancel()
                    innerA = 0f
                    val hint = scope.launch {
                        outerA = 0.2f
                        animate(CameraRadius, HintRadius, animationSpec = tween(420, easing = LinearOutSlowInEasing)) { v, _ ->
                            outerR = v
                        }
                    }
                    hintJob = hint
                    val center = Offset(size.width / 2f, size.height / 2f)
                    var dragging = false
                    var armed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val dist = (change.position - center).getDistance()
                        if (!dragging && dist > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            change.consume()
                            innerA = 0.5f
                            innerR = max(CameraRadius, dist)
                            val nowArmed = dist >= LaunchDistance
                            if (nowArmed && !armed) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            armed = nowArmed
                        }
                    }
                    if (armed) {
                        hint.cancel()
                        outerA = 0f
                        innerA = 0f
                        onLaunch()
                    } else {
                        fadeJob = scope.launch {
                            hint.join()
                            delay(50)
                            val r0 = outerR
                            val a0 = outerA
                            val ir0 = innerR
                            val ia0 = innerA
                            animate(0f, 1f, animationSpec = tween(110, easing = FastOutSlowInEasing)) { t, _ ->
                                outerR = r0 - (r0 - CameraRadius) * t * 0.7f
                                outerA = a0 * (1f - t)
                                innerR = ir0 - (ir0 - CameraRadius) * t * 0.7f
                                innerA = ia0 * (1f - t)
                            }
                            outerA = 0f
                            innerA = 0f
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        glyph()
    }
}

/**
 * Tocco su un widget che sulla FlexWindow non funziona: il blocco vero scurisce lo sfondo
 * (al 35% in 300 ms) e mostra in basso "Aprite lo smartphone per continuare." con un Flip
 * che si apre. Misure: riquadro x 38–908, y 606–800, colore (37,37,37); icona x 213–264,
 * y 650–756; maniglia x 154–297, y 1015–1024.
 */
@Composable
internal fun OpenPhoneOverlay(token: Int, text: String, fonts: LockFonts, onFinished: () -> Unit) {
    val dim = remember(token) { Animatable(0f) }
    val card = remember(token) { Animatable(0f) }
    val unfold = remember(token) { Animatable(0f) }
    LaunchedEffect(token) {
        delay(100)
        launch { dim.animateTo(0.65f, tween(300, easing = LinearEasing)) }
        launch { card.animateTo(1f, tween(130, easing = FastOutSlowInEasing)) }
        delay(50)
        unfold.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        delay(2500)
        launch { card.animateTo(0f, tween(200)) }
        dim.animateTo(0f, tween(200))
        onFinished()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = dim.value))
            .pointerInput(token) { detectTapGestures { onFinished() } },
    ) {
        Box(
            modifier = Modifier
                .offset(x = 38f.px(), y = 606f.px())
                .size(width = 870f.px(), height = 194f.px())
                .graphicsLayer {
                    alpha = card.value
                    translationY = (1f - card.value) * 40f
                }
                .clip(RoundedCornerShape(44f.px()))
                .background(Color(0xFF252525)),
        ) {
            FlipOpeningGlyph(
                progress = unfold.value,
                modifier = Modifier.offset(x = (213f - 38f - 6f).px(), y = (650f - 606f - 6f).px()).size(64f.px(), 118f.px()),
            )
            Box(
                modifier = Modifier.offset(x = (300f - 38f).px()).size(width = 460f.px(), height = 194f.px()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    textAlign = TextAlign.Center,
                    style = tightStyle(fonts.regular, 35f.pxSp(), Brush.linearGradient(listOf(Color.White, Color.White)))
                        .copy(lineHeight = 51f.pxSp()),
                )
            }
        }
        Box(
            Modifier
                .offset(x = 154f.px(), y = 1015f.px())
                .size(width = 143f.px(), height = 10f.px())
                .graphicsLayer { alpha = card.value }
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF9E9E9E)),
        )
    }
}

/**
 * Icona di un Flip che si apre: la metà di sopra parte ripiegata sulla metà di sotto
 * (si vede il retro con le due fotocamere) e ruota attorno alla cerniera fino a formare
 * il telefono aperto. [progress] va da 0 (chiuso) a 1 (aperto).
 */
@Composable
private fun FlipOpeningGlyph(progress: Float, modifier: Modifier) {
    Canvas(modifier) {
        val pad = 6f
        val w = 52f
        val half = 53f
        val stroke = 4.5f
        val r = 9f
        val left = pad
        val right = pad + w
        val hinge = pad + half
        val bottom = pad + 2 * half
        val style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val white = Color.White

        // Metà di sotto: una "U" con gli angoli in basso arrotondati.
        val lower = Path().apply {
            moveTo(left, hinge)
            lineTo(left, bottom - r)
            quadraticTo(left, bottom, left + r, bottom)
            lineTo(right - r, bottom)
            quadraticTo(right, bottom, right, bottom - r)
            lineTo(right, hinge)
        }
        drawPath(lower, white, style = style)

        // Metà di sopra: angolo dall'aperto (0) al chiuso (π); prospettiva sul bordo lontano.
        val angle = (1f - progress) * Math.PI.toFloat()
        val farY = hinge - half * cos(angle)
        val spread = w * 0.09f * sin(angle)
        val fl = left - spread
        val fr = right + spread
        val dir = if (farY < hinge) -1f else 1f
        val rr = minOf(r, kotlin.math.abs(farY - hinge) / 2f)
        val upper = Path().apply {
            moveTo(left, hinge)
            lineTo(fl, farY - dir * rr)
            quadraticTo(fl, farY, fl + rr, farY)
            lineTo(fr - rr, farY)
            quadraticTo(fr, farY, fr, farY - dir * rr)
            lineTo(right, hinge)
            if (angle > Math.PI / 2) close() // si vede il retro: anche il bordo della cerniera
        }
        drawPath(upper, white, style = style)
        if (angle > Math.PI / 2) {
            // Le due fotocamere sul retro, vicino al bordo lontano, a destra.
            val y = farY - dir * kotlin.math.abs(farY - hinge) * 0.28f
            val k = kotlin.math.abs(farY - hinge) / half
            drawCircle(white, 3.6f * k.coerceAtLeast(0.3f), Offset(fr - 17f, y))
            drawCircle(white, 3.6f * k.coerceAtLeast(0.3f), Offset(fr - 8f, y))
        }
    }
}
