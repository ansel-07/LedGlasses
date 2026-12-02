@file:OptIn(ExperimentalMaterial3Api::class)

package dev.ledglasses.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ledglasses.AppGraph
import dev.ledglasses.BuildConfig
import dev.ledglasses.R
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.components.SectionCard

@Composable
fun SettingsScreen(graph: AppGraph, onClose: () -> Unit) {
    val lib by graph.library.state.collectAsStateWithLifecycle()
    val s = lib.settings
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = { IconButton(onClick = onClose) { Ico(R.drawable.ic_back, "Volver") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard(title = "Gafas") {
                Text(
                    if (s.deviceAddress != null) "${s.deviceName} (${s.deviceAddress})" else "Ninguna vinculada",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.deviceAddress != null) {
                    FilledTonalButton(onClick = graph::forgetDevice, modifier = Modifier.padding(top = 8.dp)) { Text("Olvidar gafas") }
                }
                SwitchRow("Gafas simuladas", "Para probar la app sin las gafas: nada sale por Bluetooth.", s.simulated, graph::setSimulated)
                Text(
                    if (graph.hasKey) "Clave AES: cargada" else "Clave AES: falta (ver README → «Clave de cifrado»)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (graph.hasKey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
            SectionCard(title = "Transferencia") {
                SwitchRow(
                    "Animaciones más fluidas",
                    "Intervalo de conexión corto solo mientras se reproduce una animación. Más fotogramas por segundo, más batería.",
                    s.smoothAnimations,
                ) { on -> graph.library.updateSettings { it.copy(smoothAnimations = on) } }
                var pause by remember(s.chunkDelayMs) { mutableFloatStateOf(s.chunkDelayMs.toFloat()) }
                Text("Pausa entre trozos: ${pause.toInt()} ms", Modifier.padding(top = 8.dp))
                Text(
                    "La app oficial usa 50–60 ms. Si las imágenes llegan cortadas o raras, súbela; si van bien, bájala para animar más rápido.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = pause,
                    onValueChange = { pause = (it / 5).toInt() * 5f },
                    valueRange = 0f..100f,
                    onValueChangeFinished = { graph.library.updateSettings { it.copy(chunkDelayMs = pause.toInt()) } },
                )
            }
            SectionCard(title = "Batería (HyperOS)") {
                Text(
                    "Para que Xiaomi no cierre la app en segundo plano: Ajustes de la app → Ahorro de batería → «Sin restricciones», " +
                        "y activa «Inicio automático». Para ver los botones con el móvil bloqueado: Notificaciones → " +
                        "Pantalla de bloqueo → mostrar contenido.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FilledTonalButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                    modifier = Modifier.padding(top = 8.dp),
                ) { Text("Abrir ajustes de la app") }
            }
            SectionCard(title = "Privacidad") {
                Text(
                    "Esta app no tiene permiso de Internet: Android le impide conectarse a ningún servidor. " +
                        "Todo se guarda en el móvil y solo se comunica con las gafas por Bluetooth.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text("LedGlasses ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
