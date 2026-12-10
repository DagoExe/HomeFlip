package com.homefilp

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.homefilp.cover.CoverWatcherService

/** Schermata sul display interno: interruttore generale, stato dei permessi e pulsante di prova. */
class MainActivity : ComponentActivity() {

    private var resumeCount by mutableIntStateOf(0)
    private var appEnabled by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = dynamicDarkColorScheme(LocalContext.current)) {
                Surface(Modifier.fillMaxSize()) {
                    // Rilegge i permessi ogni volta che si torna sull'app.
                    key(resumeCount) { SetupScreen() }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appEnabled = AppSettings.isEnabled(this)
        resumeCount++
    }

    @Composable
    private fun SetupScreen() {
        val accessibilityOn = isAccessibilityEnabled()
        val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(this)
            .contains(packageName)

        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("HomeFilp", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Schermata di blocco in stile One UI 8 per lo schermo esterno.",
                style = MaterialTheme.typography.bodyMedium,
            )

            EnabledCard()

            PermissionCard(
                title = "Servizio di accessibilità",
                description = "Serve per aprire la nostra schermata sulla FlexWindow dopo lo sblocco.",
                granted = accessibilityOn,
                onOpen = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            )
            PermissionCard(
                title = "Accesso alle notifiche",
                description = "Serve per la musica nella Now Bar e, più avanti, per timer e mappe.",
                granted = listenerOn,
                onOpen = {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                },
            )

            Button(
                onClick = { CoverWatcherService.instance?.launchCoverScreen("manuale") },
                enabled = accessibilityOn && appEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Apri sulla FlexWindow (a telefono chiuso)")
            }
        }
    }

    /** Interruttore generale: spento, sulla FlexWindow resta la home di One UI. */
    @Composable
    private fun EnabledCard() {
        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (appEnabled) "HomeFlip attivo" else "HomeFlip disattivato",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (appEnabled) {
                            "Dopo lo sblocco a telefono chiuso la FlexWindow mostra la nostra schermata."
                        } else {
                            "La FlexWindow resta quella di One UI. I permessi restano concessi: " +
                                "basta riaccendere per tornare come prima."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = appEnabled,
                    onCheckedChange = {
                        AppSettings.setEnabled(this@MainActivity, it)
                        appEnabled = it
                    },
                )
            }
        }
    }

    @Composable
    private fun PermissionCard(
        title: String,
        description: String,
        granted: Boolean,
        onOpen: () -> Unit,
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall)
                Text(
                    if (granted) "✅ Attivo" else "❌ Non attivo",
                    style = MaterialTheme.typography.labelLarge,
                )
                if (!granted) {
                    OutlinedButton(onClick = onOpen) { Text("Apri impostazioni") }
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
}
