@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.ledglasses.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ledglasses.AppGraph
import dev.ledglasses.R
import dev.ledglasses.data.LibraryState
import dev.ledglasses.data.PlaylistEntry
import dev.ledglasses.protocol.Presets
import dev.ledglasses.service.GlassesService
import dev.ledglasses.ui.components.AnimatedMatrix
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.components.LedMatrix
import dev.ledglasses.ui.components.SectionCard

/** Intervalos del ciclado automático (s). */
val CYCLE_OPTIONS = listOf(5, 10, 15, 20, 30, 45, 60, 90, 120, 180, 300, 600, 900, 1800)

@Composable
fun CycleScreen(graph: AppGraph, lib: LibraryState, padding: PaddingValues) {
    val now by graph.player.now.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val s = lib.settings

    LazyColumn(
        modifier = Modifier.padding(padding),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ciclo automático", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "También puedes pasar a mano desde la notificación, incluso con el móvil bloqueado.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = s.autoCycle, onCheckedChange = graph.player::setAutoCycle)
                }
                var index by remember(s.cycleSeconds) {
                    mutableFloatStateOf(CYCLE_OPTIONS.indexOfFirst { it >= s.cycleSeconds }.coerceAtLeast(0).toFloat())
                }
                Text("Cambiar cada ${GlassesService.formatSeconds(CYCLE_OPTIONS[index.toInt()])}", Modifier.padding(top = 12.dp))
                Slider(
                    value = index,
                    onValueChange = { index = it },
                    valueRange = 0f..CYCLE_OPTIONS.lastIndex.toFloat(),
                    steps = CYCLE_OPTIONS.size - 2,
                    onValueChangeFinished = { graph.library.updateSettings { it.copy(cycleSeconds = CYCLE_OPTIONS[index.toInt()]) } },
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Lista (${lib.playlist.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { adding = true }) { Text("Añadir") }
            }
        }
        if (lib.playlist.isEmpty()) {
            item { Text("La lista está vacía.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        itemsIndexed(lib.playlist) { i, entry ->
            PlaylistRow(
                graph, lib, entry,
                current = now.position == i,
                onPlay = { graph.player.play(i) },
                onUp = if (i > 0) ({ move(graph, i, i - 1) }) else null,
                onDown = if (i < lib.playlist.lastIndex) ({ move(graph, i, i + 1) }) else null,
                onRemove = { graph.library.update { st -> st.copy(playlist = st.playlist.filterIndexed { j, _ -> j != i }) } },
            )
        }
    }
    if (adding) AddEntrySheet(lib, onDismiss = { adding = false }) { entry ->
        graph.library.update { it.copy(playlist = it.playlist + entry) }
        adding = false
    }
}

private fun move(graph: AppGraph, from: Int, to: Int) = graph.library.update { st ->
    st.copy(playlist = st.playlist.toMutableList().apply { add(to, removeAt(from)) })
}

@Composable
private fun EntryThumb(lib: LibraryState, entry: PlaylistEntry, modifier: Modifier) {
    when (entry) {
        is PlaylistEntry.UserSprite -> LedMatrix(lib.sprite(entry.id)?.sprite, modifier, glow = false)
        is PlaylistEntry.UserAnimation -> lib.animation(entry.id).let { a ->
            AnimatedMatrix(a?.let(lib::framesOf).orEmpty(), modifier, glow = false, loop = a?.loop ?: true)
        }
        is PlaylistEntry.FactoryImage -> LedMatrix(Presets.factoryImages.getOrNull(entry.index), modifier, glow = false)
        is PlaylistEntry.FactoryAnimation -> Box(modifier, contentAlignment = Alignment.Center) {
            LedMatrix(null, Modifier.fillMaxWidth(), glow = false)
            Text(if (entry.index < 0) "∞" else "${entry.index + 1}", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PlaylistRow(
    graph: AppGraph,
    lib: LibraryState,
    entry: PlaylistEntry,
    current: Boolean,
    onPlay: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val (title, kind) = graph.player.describe(entry)
    Card(
        onClick = onPlay,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = if (current) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            EntryThumb(lib, entry, Modifier.width(88.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                Text(kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { onUp?.invoke() }, enabled = onUp != null) { Ico(R.drawable.ic_up, "Subir") }
            IconButton(onClick = { onDown?.invoke() }, enabled = onDown != null) { Ico(R.drawable.ic_down, "Bajar") }
            IconButton(onClick = onRemove) { Ico(R.drawable.ic_clear, "Quitar de la lista") }
        }
    }
}

@Composable
private fun AddEntrySheet(lib: LibraryState, onDismiss: () -> Unit, onAdd: (PlaylistEntry) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Añadir a la lista", style = MaterialTheme.typography.titleLarge) }
            if (lib.animations.isNotEmpty()) {
                item { Text("Mis animaciones", style = MaterialTheme.typography.titleSmall) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lib.animations, key = { it.id }) { a ->
                            PickCard(a.name, onClick = { onAdd(PlaylistEntry.UserAnimation(a.id)) }) {
                                AnimatedMatrix(lib.framesOf(a), Modifier.fillMaxWidth(), glow = false, loop = a.loop)
                            }
                        }
                    }
                }
            }
            if (lib.sprites.isNotEmpty()) {
                item { Text("Mis sprites", style = MaterialTheme.typography.titleSmall) }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(lib.sprites, key = { it.id }) { sp ->
                            PickCard(sp.name, onClick = { onAdd(PlaylistEntry.UserSprite(sp.id)) }) {
                                LedMatrix(sp.sprite, Modifier.fillMaxWidth(), glow = false)
                            }
                        }
                    }
                }
            }
            item { Text("Imágenes de fábrica", style = MaterialTheme.typography.titleSmall) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(Presets.factoryImages) { i, sp ->
                        PickCard("Imagen ${i + 1}", onClick = { onAdd(PlaylistEntry.FactoryImage(i)) }) {
                            LedMatrix(sp, Modifier.fillMaxWidth(), glow = false)
                        }
                    }
                }
            }
            item { Text("Animaciones de fábrica", style = MaterialTheme.typography.titleSmall) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(Presets.FACTORY_ANIMATIONS) { i ->
                        FilterChip(selected = false, onClick = { onAdd(PlaylistEntry.FactoryAnimation(i)) }, label = { Text("${i + 1}") })
                    }
                    FilterChip(selected = false, onClick = { onAdd(PlaylistEntry.FactoryAnimation(-1)) }, label = { Text("Todas en bucle") })
                }
            }
        }
    }
}

@Composable
private fun PickCard(label: String, onClick: () -> Unit, thumb: @Composable () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.width(112.dp).padding(6.dp)) {
            thumb()
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
