package com.homefilp.debug

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.util.Log
import com.homefilp.MainActivity

/**
 * Notifiche di prova per la Now Bar (solo build di debug), per confrontare la nostra card con
 * quella di One UI senza dover avviare timer o navigazioni vere:
 *
 * `adb shell am broadcast -a com.homefilp.debug.ONGOING -p com.homefilp --es kind samsung|promoted|clear`
 *
 * - `samsung`: extra `android.ongoingActivityNoti.*` ("notifiche live" di Samsung) con cronometro;
 *   `samsung-small` e `samsung-red` aggiungono `android.showSmallIcon` (icona piccola invece di quella
 *   dell'app), con l'icona vettoriale o con una bitmap colorata;
 * - `promoted`: notifica in evidenza di Android 16 (extra `android.requestPromotedOngoing`, `ProgressStyle`);
 * - `clear`: toglie le notifiche di prova;
 * - `icon-red|icon-white|icon-opaque|icon-app`: notifica normale con un'icona piccola di prova, per la
 *   regola dei colori della barra di stato ([com.homefilp.media.GrayscaleIcon]): bitmap colorata,
 *   bitmap bianca con trasparenza, bitmap grigia senza trasparenza, icona adattiva dell'app. La nostra
 *   barra di stato la mostra (tag [STATUS_TAG]) come quella di un'altra app.
 */
object NowBarProbe {
    private const val TAG = "HomeFilp/NowBarProbe"
    const val CHANNEL = "nowbar_probe"
    private const val PREFIX = "android.ongoingActivityNoti."

    fun run(context: Context, kind: String?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Prova Now Bar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        when (kind) {
            "clear" -> {
                nm.cancel(ID_SAMSUNG)
                nm.cancel(ID_PROMOTED)
                nm.cancel(STATUS_TAG, ID_STATUS)
            }
            "icon-red", "icon-white", "icon-opaque", "icon-app" -> {
                val icon = when (kind) {
                    "icon-app" -> Icon.createWithResource(context, com.homefilp.R.mipmap.ic_launcher)
                    else -> Icon.createWithBitmap(probeBitmap(kind))
                }
                val n = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(icon)
                    .setContentTitle("Prova icona")
                    .setContentText(kind)
                    .setContentIntent(open)
                    .build()
                nm.notify(STATUS_TAG, ID_STATUS, n)
                Log.i(TAG, "Notifica con icona $kind pubblicata")
            }
            "promoted" -> {
                val n = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(Icon.createWithResource("android", android.R.drawable.ic_menu_directions))
                    .setContentTitle("Consegna in arrivo")
                    .setContentText("Tra 12 minuti")
                    .setOngoing(true)
                    .setContentIntent(open)
                    .setStyle(Notification.ProgressStyle().setProgress(40))
                    // `setRequestPromotedOngoing` è dell'API 36.1, non nella platform 36 installata: l'extra è lo stesso.
                    .addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
                    .build()
                nm.notify(ID_PROMOTED, n)
                Log.i(TAG, "Notifica in evidenza pubblicata")
            }
            else -> {
                val extras = Bundle().apply {
                    putInt(PREFIX + "style", 1)
                    putString(PREFIX + "primaryInfo", "Prova HomeFilp")
                    putString(PREFIX + "secondaryInfo", "Attività in corso")
                    putString(PREFIX + "nowbarPrimaryInfo", "Prova HomeFilp")
                    putString(PREFIX + "nowbarSecondaryInfo", "Attività in corso")
                    putParcelable(PREFIX + "chipIcon", Icon.createWithResource("android", android.R.drawable.ic_lock_idle_alarm))
                    putInt(PREFIX + "chipBgColor", Color.parseColor("#FF3E91FF"))
                }
                if (kind == "samsung-small" || kind == "samsung-red") extras.putBoolean("android.showSmallIcon", true)
                val small = if (kind == "samsung-red") Icon.createWithBitmap(probeBitmap("icon-red"))
                else Icon.createWithResource("android", android.R.drawable.ic_lock_idle_alarm)
                val n = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(small)
                    .setContentTitle("Prova HomeFilp")
                    .setContentText("Attività in corso")
                    .setOngoing(true)
                    .setUsesChronometer(true)
                    .setWhen(System.currentTimeMillis())
                    .setContentIntent(open)
                    .addExtras(extras)
                    .build()
                nm.notify(ID_SAMSUNG, n)
                Log.i(TAG, "Notifica live Samsung pubblicata")
            }
        }
    }

    private const val ID_SAMSUNG = 7101
    private const val ID_PROMOTED = 7102
    private const val ID_STATUS = 7103
    const val STATUS_TAG = "homefilp-status-probe"

    /** 96×96: un cerchio rosso e uno blu, un cerchio bianco, o un quadrato grigio pieno. */
    private fun probeBitmap(kind: String): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        when (kind) {
            "icon-red" -> {
                p.color = Color.rgb(230, 40, 60); c.drawCircle(38f, 48f, 34f, p)
                p.color = Color.rgb(40, 200, 230); c.drawCircle(62f, 48f, 26f, p)
            }
            "icon-white" -> { p.color = Color.WHITE; c.drawCircle(48f, 48f, 40f, p) }
            else -> c.drawColor(Color.rgb(150, 150, 150))
        }
        return b
    }
}
