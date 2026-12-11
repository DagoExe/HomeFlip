package com.homefilp

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import com.homefilp.cover.CoverWatcherService
import java.io.File

/**
 * Schermata sul display interno, rifatta come una pagina delle Impostazioni di One UI 9:
 * titolo nella barra in alto, interruttore principale a pillola, descrizione, gruppi di voci su schede.
 * Misure e colori presi dagli screenshot delle Impostazioni vere sul telefono (11/12/2026); i colori
 * vengono dalla Tavolozza colori di sistema, quindi seguono quella scelta dall'utente.
 */
class MainActivity : ComponentActivity() {

    private var resumeCount by mutableIntStateOf(0)
    private var appEnabled by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val palette = OneUiPalette.of(this, isDark())
        // Il tema dell'app è scuro: senza questo, in modalità chiara si vedrebbe un lampo nero all'avvio.
        window.setBackgroundDrawable(ColorDrawable(palette.background.toArgb()))
        setContent {
            val colors = remember { OneUiPalette.of(this, isDark()) }
            MaterialTheme(colorScheme = if (colors.dark) darkColorScheme() else lightColorScheme()) {
                CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = OneUiSans.family)) {
                    // Rilegge i permessi ogni volta che si torna sull'app.
                    key(resumeCount) { SetupScreen(colors) }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appEnabled = AppSettings.isEnabled(this)
        resumeCount++
    }

    private fun isDark(): Boolean =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    @Composable
    private fun SetupScreen(c: OneUiPalette) {
        val accessibilityOn = isAccessibilityEnabled()
        val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)
        val version = remember {
            runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        }
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        Column(
            Modifier
                .fillMaxSize()
                .background(c.background),
        ) {
            Toolbar(c, "HomeFlip", statusBar)
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    MasterSwitch(c, appEnabled) {
                        AppSettings.setEnabled(this@MainActivity, it)
                        appEnabled = it
                    }
                    Text(
                        if (appEnabled) {
                            "Dopo lo sblocco a telefono chiuso, la FlexWindow mostra la schermata di blocco " +
                                "in stile One UI 8 con la Now Bar, al posto del Now Brief."
                        } else {
                            "La FlexWindow resta quella di One UI. Le autorizzazioni restano concesse: " +
                                "riattivando, tutto torna come prima."
                        },
                        color = c.description,
                        fontSize = 13.8.sp,
                        lineHeight = 22.7.sp,
                        modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 20.dp),
                    )
                }
                item {
                    SectionTitle(c, "Autorizzazioni")
                    Group(c) {
                        SettingRow(
                            c = c,
                            icon = Icons.Outlined.AccessibilityNew,
                            title = "Servizio di accessibilità",
                            summary = if (accessibilityOn) "Attivo" else "Non attivo · Toccate per attivarlo",
                            warning = !accessibilityOn,
                            onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        )
                        RowDivider(c)
                        SettingRow(
                            c = c,
                            icon = Icons.Outlined.Notifications,
                            title = "Accesso alle notifiche",
                            summary = if (listenerOn) "Attivo" else "Non attivo · Toccate per attivarlo",
                            warning = !listenerOn,
                            onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        )
                    }
                }
                item {
                    SectionTitle(c, "Prova")
                    Group(c) {
                        SettingRow(
                            c = c,
                            icon = Icons.Outlined.PhoneAndroid,
                            title = "Apri sulla FlexWindow",
                            summary = "Con il telefono chiuso",
                            enabled = accessibilityOn && appEnabled,
                            onClick = { CoverWatcherService.instance?.launchCoverScreen("manuale") },
                        )
                    }
                }
                item {
                    Spacer(Modifier.height(16.dp))
                    Group(c) {
                        SettingRow(
                            c = c,
                            icon = Icons.Outlined.Info,
                            title = "Informazioni su HomeFlip",
                            summary = "Versione $version",
                            onClick = {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/DagoExe/HomeFlip")))
                            },
                        )
                    }
                    Spacer(Modifier.height(navBar + 24.dp))
                }
            }
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, CoverWatcherService::class.java)
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    /** Barra in alto: titolo in grassetto col colore della tavolozza, come nelle Impostazioni. */
    @Composable
    private fun Toolbar(c: OneUiPalette, title: String, topInset: Dp) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = topInset)
                .height(64.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                title,
                color = c.primary,
                fontSize = 19.2.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 28.dp, top = 6.dp),
            )
        }
    }

    /** L'interruttore principale delle pagine di One UI ("Attivato"/"Disattivato"): si tocca tutto. */
    @Composable
    private fun MasterSwitch(c: OneUiPalette, checked: Boolean, onChange: (Boolean) -> Unit) {
        val fg by animateColorAsState(if (checked) c.primary else c.text, label = "masterText")
        Row(
            Modifier
                .padding(horizontal = 10.dp)
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(c.masterBackground)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
                .padding(start = 18.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (checked) "Attivato" else "Disattivato",
                color = fg,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            OneUiSwitch(c, checked)
        }
    }

    /** Cursore di One UI: pista 32×20 dp, pallino bianco da 16 dp a 2 dp dal bordo. */
    @Composable
    private fun OneUiSwitch(c: OneUiPalette, checked: Boolean) {
        val position by animateFloatAsState(if (checked) 1f else 0f, tween(220), label = "thumb")
        val track by animateColorAsState(if (checked) c.switchOn else c.switchOff, label = "track")
        Canvas(Modifier.size(width = 32.dp, height = 20.dp)) {
            val h = size.height
            drawRoundRect(track, cornerRadius = CornerRadius(h / 2, h / 2))
            val inset = 2.dp.toPx()
            val r = (h - 2 * inset) / 2
            val x = inset + r + position * (size.width - 2 * inset - 2 * r)
            drawCircle(c.switchThumb, radius = r, center = Offset(x, h / 2))
        }
    }

    /** Titoletto di sezione, col secondo colore della tavolozza. */
    @Composable
    private fun SectionTitle(c: OneUiPalette, text: String) {
        Text(
            text,
            color = c.secondary,
            fontSize = 12.9.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 29.dp, top = 30.dp, bottom = 12.dp),
        )
    }

    /** Gruppo di voci su una scheda arrotondata. */
    @Composable
    private fun Group(c: OneUiPalette, content: @Composable () -> Unit) {
        Column(
            Modifier
                .padding(horizontal = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(c.card),
        ) { content() }
    }

    @Composable
    private fun RowDivider(c: OneUiPalette) {
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(c.divider),
        )
    }

    /** Voce con icona a un colore, titolo e valore grigio sotto. */
    @Composable
    private fun SettingRow(
        c: OneUiPalette,
        icon: ImageVector,
        title: String,
        summary: String,
        warning: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(enabled = enabled, onClick = onClick)
                .alpha(if (enabled) 1f else 0.4f)
                .padding(start = 21.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = c.icon, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = c.text, fontSize = 16.6.sp, lineHeight = 22.sp)
                Text(
                    summary,
                    color = if (warning) c.warning else c.summary,
                    fontSize = 11.8.sp,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

/** One UI Sans, il carattere di sistema di Samsung, coi pesi presi dall'asse `wght`. */
private object OneUiSans {
    val family: FontFamily by lazy {
        runCatching {
            val file = File("/system/fonts/OneUISans-VF.ttf")
            require(file.canRead())
            FontFamily(listOf(400, 600, 700).map { Font(file, FontWeight(it)) })
        }.getOrDefault(FontFamily.Default)
    }
}

/**
 * Colori delle Impostazioni di One UI 9. Al buio misurati sul telefono (11/12/2026), con la
 * Tavolozza colori dietro: titolo e "Attivato" `system_accent1_200`, cursore `system_accent1_300`,
 * titoletti `system_accent2_300`, schede `system_neutral2_900`. In chiaro non sono stati misurati.
 */
@Immutable
private data class OneUiPalette(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    val masterBackground: Color,
    val primary: Color,
    val secondary: Color,
    val text: Color,
    val description: Color,
    val summary: Color,
    val icon: Color,
    val warning: Color,
    val divider: Color,
    val switchOn: Color,
    val switchOff: Color,
    val switchThumb: Color,
) {
    companion object {
        /**
         * One UI dà alle app di terzi la tavolozza di Google (`SemWT_G_MonetPalette`, per esempio
         * `system_accent1_200` arancione `#F6BD63`) e alle sue la propria (beige `#D3C5A8`, quella delle
         * Impostazioni). Le risorse lette dal contesto delle Impostazioni danno la seconda.
         */
        private fun samsungContext(context: Context): Context =
            runCatching { context.createPackageContext("com.android.settings", 0) }.getOrNull() ?: context

        /** Media canale per canale in sRGB (`lerp` di Compose mescola in uno spazio lineare). */
        private fun mixSrgb(a: Color, b: Color, t: Float) =
            Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)

        fun of(context: Context, dark: Boolean): OneUiPalette {
            val source = samsungContext(context)
            fun sys(id: Int) = Color(source.getColor(id))
            return if (dark) {
                OneUiPalette(
                    dark = true,
                    background = Color(0xFF010101),
                    card = sys(android.R.color.system_neutral2_900),
                    // Misurato #171512 con accent1_900 #201A10: un grigio #121212 tinto al 36% (in sRGB).
                    masterBackground = mixSrgb(Color(0xFF121212), sys(android.R.color.system_accent1_900), 0.36f),
                    primary = sys(android.R.color.system_accent1_200),
                    secondary = sys(android.R.color.system_accent2_300),
                    text = Color(0xFFFCFCFF),
                    description = Color(0xFFE9E9EC),
                    summary = Color(0xFFA3A3A7),
                    icon = Color(0xFFFAFAFA),
                    warning = Color(0xFFFF6B5E),
                    divider = Color(0xFF3A3A3D),
                    switchOn = sys(android.R.color.system_accent1_300),
                    switchOff = Color(0xFF4A4A4E),
                    switchThumb = Color(0xFFFCFCFC),
                )
            } else {
                OneUiPalette(
                    dark = false,
                    background = Color(0xFFF6F6F8),
                    card = sys(android.R.color.system_neutral2_10),
                    masterBackground = mixSrgb(Color(0xFFF0F0F2), sys(android.R.color.system_accent1_100), 0.55f),
                    primary = sys(android.R.color.system_accent1_700),
                    secondary = sys(android.R.color.system_accent2_600),
                    text = Color(0xFF010101),
                    description = Color(0xFF3B3B3E),
                    summary = Color(0xFF737377),
                    icon = Color(0xFF252528),
                    warning = Color(0xFFD93A2F),
                    divider = Color(0xFFDDDDE0),
                    switchOn = sys(android.R.color.system_accent1_400),
                    switchOff = Color(0xFFCFCFD3),
                    switchThumb = Color(0xFFFCFCFC),
                )
            }
        }
    }
}
