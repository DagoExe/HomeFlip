package com.homefilp.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Log

/**
 * Misure, colori e icone presi dalle app di sistema mentre l'app gira, invece di copiarli:
 * se un aggiornamento di One UI li cambia, li seguiamo da soli.
 *
 * - **Always On Display** (`com.samsung.android.app.aodservice`): contiene il "sublauncher" che
 *   disegna blocco e Now Bar della FlexWindow (`sub_launcher_nowbar_*`).
 * - **System UI**: icone della barra di stato (per esempio la foglia del risparmio energetico).
 *
 * Le misure si leggono in dp (indipendenti dalla densità con cui è creato il contesto del pacchetto).
 */
object SystemRes {
    private const val TAG = "HomeFilp/SystemRes"
    const val AOD = "com.samsung.android.app.aodservice"
    const val SYSTEM_UI = "com.android.systemui"

    private val contexts = HashMap<String, Context?>()
    private val dims = HashMap<String, Float>()

    private fun pkg(context: Context, pkg: String): Context? = synchronized(contexts) {
        contexts.getOrPut(pkg) {
            try {
                context.createPackageContext(pkg, 0)
            } catch (e: Exception) {
                Log.w(TAG, "Pacchetto $pkg non disponibile", e)
                null
            }
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun id(res: Resources, pkg: String, type: String, name: String): Int =
        res.getIdentifier(name, type, pkg)

    /** Una dimensione di [pkg] in dp, o [fallback] se manca. */
    fun dp(context: Context, name: String, fallback: Float, pkg: String = AOD): Float =
        synchronized(dims) {
            dims.getOrPut("$pkg/$name") {
                val res = pkg(context, pkg)?.resources ?: return@getOrPut fallback
                val id = id(res, pkg, "dimen", name)
                if (id == 0) {
                    Log.w(TAG, "Dimensione $name non trovata in $pkg")
                    fallback
                } else {
                    res.getDimension(id) / res.displayMetrics.density
                }
            }
        }

    /** Un colore di [pkg] come ARGB, o [fallback] se manca. */
    fun color(context: Context, name: String, fallback: Int, pkg: String = AOD): Int {
        val c = pkg(context, pkg) ?: return fallback
        val id = id(c.resources, pkg, "color", name)
        return if (id == 0) fallback else try {
            c.getColor(id)
        } catch (e: Exception) {
            fallback
        }
    }

    /** Un'icona di [pkg], o null se manca. */
    fun drawable(context: Context, name: String, pkg: String = SYSTEM_UI): Drawable? {
        val c = pkg(context, pkg) ?: return null
        val id = id(c.resources, pkg, "drawable", name)
        if (id == 0) {
            Log.w(TAG, "Icona $name non trovata in $pkg")
            return null
        }
        return try {
            c.getDrawable(id)
        } catch (e: Exception) {
            Log.w(TAG, "Icona $name non caricabile", e)
            null
        }
    }
}
