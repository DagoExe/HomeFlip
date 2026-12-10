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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.homefilp.cover.CoverWatcherService

/** Schermata sul display interno: stato dei permessi e pulsante di prova. */
class MainActivity : ComponentActivity() {

    private var resumeCount by mutableIntStateOf(0)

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
                enabled = accessibilityOn,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Apri sulla FlexWindow (a telefono chiuso)")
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
