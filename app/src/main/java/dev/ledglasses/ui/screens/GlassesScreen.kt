@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.ledglasses.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ledglasses.AppGraph
import dev.ledglasses.R
import dev.ledglasses.ble.LinkState
import dev.ledglasses.data.LibraryState
import dev.ledglasses.data.PlaylistEntry
import dev.ledglasses.player.NowShowing
import dev.ledglasses.protocol.Presets
import dev.ledglasses.service.GlassesService
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.components.LedMatrix
import dev.ledglasses.ui.components.SectionCard

@Composable
fun GlassesScreen(graph: AppGraph, lib: LibraryState, padding: PaddingValues) {
    val link by graph.linkState.collectAsStateWithLifecycle()
    val now by graph.player.now.collectAsStateWithLifecycle()
    var scanning by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { ConnectionCard(link, lib, graph.hasKey, onScan = { scanning = true }, onForget = graph::forgetDevice) }
        item {
            NowShowingCard(now, onPrevious = graph.player::previous, onToggle = graph.player::toggleAutoCycle, onNext = { graph.player.next() })
        }
        item { QuickControls(lib.settings.brightness, onBrightness = graph::setBrightness, onPower = graph::setPower) }
        item {
            SectionCard(title = "Imágenes de fábrica") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(Presets.factoryImages) { i, sprite ->
                        LedMatrix(
                            sprite,
                            Modifier
                                .width(96.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { graph.player.show(PlaylistEntry.FactoryImage(i)) }
                                .padding(4.dp),
                            glow = false,
                        )
                    }
                }
            }
        }
        item {
            SectionCard(title = "Animaciones de fábrica") {
                Text(
                    "Guardadas en el firmware: se activan con un comando, sin enviar fotogramas (lo más eficiente).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(Presets.FACTORY_ANIMATIONS) { i ->
                        FilterChip(selected = false, onClick = { graph.player.show(PlaylistEntry.FactoryAnimation(i)) }, label = { Text("${i + 1}") })
                    }
                    FilterChip(selected = false, onClick = { graph.player.show(PlaylistEntry.FactoryAnimation(-1)) }, label = { Text("Todas en bucle") })
                }
            }
        }
    }
    if (scanning) ScanSheet(graph, onDismiss = { scanning = false })
}

@Composable
private fun ConnectionCard(link: LinkState, lib: LibraryState, hasKey: Boolean, onScan: () -> Unit, onForget: () -> Unit) {
    val s = lib.settings
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(R.drawable.ic_bluetooth, null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val (title, detail) = when (link) {
                    is LinkState.Connected -> "Conectadas" to link.name
                    LinkState.Connecting -> "Conectando…" to (s.deviceName ?: "")
                    LinkState.Waiting -> "Esperando a las gafas" to "Se conectarán solas cuando estén encendidas y cerca"
                    LinkState.Idle -> "Sin gafas" to "Búscalas una vez y la app las recordará"
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!s.simulated) {
                if (s.deviceAddress == null) Button(onClick = onScan) { Text("Buscar") } else TextButton(onClick = onForget) { Text("Olvidar") }
            }
        }
        if (link == LinkState.Connecting) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
        if (s.simulated) {
            Text("Modo simulado activo (Ajustes).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 8.dp))
        } else if (!hasKey) {
            Text(
                "Falta la clave AES (secrets.properties): la app no puede hablar con las gafas. Ver README.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun NowShowingCard(now: NowShowing, onPrevious: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    SectionCard {
        Box(contentAlignment = Alignment.Center) {
            LedMatrix(now.frame, Modifier.fillMaxWidth())
            if (now.frame == null && now.subtitle == "De fábrica") {
                Text("Animación del firmware", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val position = if (now.position >= 0) "${now.position + 1}/${now.total} · " else ""
                Text("$position${now.title}", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                val cycle = if (now.autoCycle) "Cambia cada ${GlassesService.formatSeconds(now.cycleSeconds)}" else "Ciclo en pausa"
                Text(
                    if (now.sendFailed) "⚠ No se pudo enviar" else listOf(now.subtitle, cycle).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (now.sendFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalIconButton(onClick = onPrevious) { Ico(R.drawable.ic_prev, "Anterior") }
            FilledIconButton(onClick = onToggle, modifier = Modifier.padding(horizontal = 4.dp).size(48.dp)) {
                Ico(if (now.autoCycle) R.drawable.ic_pause else R.drawable.ic_play, if (now.autoCycle) "Pausar ciclo" else "Reanudar ciclo")
            }
            FilledTonalIconButton(onClick = onNext) { Ico(R.drawable.ic_next, "Siguiente") }
        }
    }
}

@Composable
private fun QuickControls(brightness: Int, onBrightness: (Int) -> Unit, onPower: (Boolean) -> Unit) {
    var value by remember(brightness) { mutableFloatStateOf(brightness.toFloat()) }
    SectionCard(title = "Pantalla") {
        Text("Brillo: ${value.toInt()} %", style = MaterialTheme.typography.bodyMedium)
        Slider(value = value, onValueChange = { value = it }, valueRange = 1f..100f, onValueChangeFinished = { onBrightness(value.toInt()) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { onPower(true) }, modifier = Modifier.weight(1f)) { Text("Encender LEDs") }
            FilledTonalButton(onClick = { onPower(false) }, modifier = Modifier.weight(1f)) { Text("Apagar LEDs") }
        }
    }
}

@Composable
private fun ScanSheet(graph: AppGraph, onDismiss: () -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    val results by graph.scanner.results.collectAsStateWithLifecycle()
    val running by graph.scanner.scanning.collectAsStateWithLifecycle()
    LaunchedEffect(showAll) { graph.scanner.start(showAll) }
    DisposableEffect(Unit) { onDispose { graph.scanner.stop() } }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text("Buscar gafas", style = MaterialTheme.typography.titleLarge)
            Text(
                "Enciende las gafas y acércalas. La búsqueda se para sola a los 15 s.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Text("Mostrar todos los dispositivos", Modifier.weight(1f))
                Switch(checked = showAll, onCheckedChange = { showAll = it })
            }
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn {
                items(results, key = { it.address }) { d ->
                    ListItem(
                        headlineContent = { Text(d.name ?: "Sin nombre") },
                        supportingContent = { Text("${d.address} · ${d.rssi} dBm") },
                        trailingContent = { if (d.isGlasses) Text("Gafas", color = MaterialTheme.colorScheme.primary) },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.clickable {
                            graph.selectDevice(d.address, d.name ?: d.address)
                            onDismiss()
                        },
                    )
                }
            }
            if (!running) {
                TextButton(onClick = { graph.scanner.start(showAll) }) { Text(if (results.isEmpty()) "No se encontró nada. Buscar de nuevo" else "Buscar de nuevo") }
            }
        }
    }
}
