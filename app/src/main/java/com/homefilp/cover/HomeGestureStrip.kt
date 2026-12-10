package com.homefilp.cover

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Striscia invisibile lungo il bordo in basso della FlexWindow, mostrata solo quando in primo
 * piano c'è la home di sistema (i widget). Sulla home il gesto Home non produce eventi di
 * finestra (si è già sulla home), quindi lo riconosciamo qui: dito che parte dal bordo e sale.
 *
 * Copre solo la parte a sinistra delle fotocamere (x 0–428), dove sta la barretta della home
 * (x 154–297, y 1015–1024), ed è alta [HEIGHT_PX]: i widget restano toccabili.
 */
class HomeGestureStrip(
    private val service: AccessibilityService,
    private val onSwipeUp: () -> Unit,
) {
    private companion object {
        const val TAG = "HomeFilp/Cover"
        const val WIDTH_PX = 428
        const val HEIGHT_PX = 70
        /** Quanto deve salire il dito (px) perché sia il gesto Home e non un tocco. */
        const val SWIPE_PX = 40f
    }

    private var view: View? = null
    private var windowManager: WindowManager? = null

    val isShown: Boolean get() = view != null

    @SuppressLint("ClickableViewAccessibility")
    fun show(display: Display) {
        if (view != null) return
        val context = service.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null)
        val wm = context.getSystemService(WindowManager::class.java)
        val strip = View(context)
        var downY = 0f
        // Il sistema manda CANCEL anche senza un tocco (es. quando la finestra viene coperta):
        // conta solo se il dito è partito davvero dalla striscia.
        var tracking = false
        strip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    tracking = true
                }
                MotionEvent.ACTION_MOVE -> if (tracking && downY - event.rawY > SWIPE_PX) {
                    tracking = false
                    onSwipeUp()
                }
                // Il sistema ha riconosciuto il suo gesto e si è preso il dito: era il gesto Home.
                MotionEvent.ACTION_CANCEL -> if (tracking) {
                    tracking = false
                    onSwipeUp()
                }
                MotionEvent.ACTION_UP -> tracking = false
            }
            true
        }
        val params = WindowManager.LayoutParams(
            WIDTH_PX,
            HEIGHT_PX,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSPARENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            title = "HomeFilp gesto Home"
        }
        try {
            wm.addView(strip, params)
            view = strip
            windowManager = wm
            Log.i(TAG, "Striscia del gesto Home mostrata")
        } catch (e: Exception) {
            Log.w(TAG, "Striscia del gesto Home non mostrabile", e)
        }
    }

    fun hide() {
        val strip = view ?: return
        try {
            windowManager?.removeViewImmediate(strip)
        } catch (e: Exception) {
            Log.w(TAG, "Striscia del gesto Home già rimossa", e)
        }
        view = null
        windowManager = null
        Log.i(TAG, "Striscia del gesto Home nascosta")
    }
}
