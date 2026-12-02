@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.ledglasses.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ledglasses.AppGraph
import dev.ledglasses.R
import dev.ledglasses.data.Animation
import dev.ledglasses.data.Frame
import dev.ledglasses.data.LibraryState
import dev.ledglasses.data.PlaylistEntry
import dev.ledglasses.data.SpriteItem
import dev.ledglasses.data.newId
import dev.ledglasses.ui.components.AnimatedMatrix
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.components.LedMatrix
import dev.ledglasses.ui.components.SectionCard
import dev.ledglasses.ui.components.ToolChip

@Composable
fun AnimationsScreen(graph: AppGraph, lib: LibraryState, padding: PaddingValues, onEdit: (String) -> Unit) {
    if (lib.animations.isEmpty()) {
        EmptyHint(padding, "Aún no hay animaciones. Crea una con el botón + a partir de tus sprites.")
        return
    }
    LazyColumn(
        modifier = Modifier.padding(padding),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(lib.animations, key = { it.id }) { anim ->
            val frames = lib.framesOf(anim)
            Card(onClick = { onEdit(anim.id) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AnimatedMatrix(frames, Modifier.width(128.dp), glow = false, loop = anim.loop)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(anim.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${frames.size} fotogramas · " + if (anim.loop) "${"%.1f".format(frames.sumOf { it.second } / 1000.0)} s en bucle" else "una vez y se queda fija",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { graph.player.show(PlaylistEntry.UserAnimation(anim.id)) }) { Ico(R.drawable.ic_play, "Reproducir en las gafas") }
                }
            }
        }
    }
}

private enum class PickMode { Add, Replace }

@Composable
fun AnimationEditorScreen(graph: AppGraph, id: String, onClose: () -> Unit, onNewSprite: () -> Unit) {
    val lib by graph.library.state.collectAsStateWithLifecycle()
    val original = remember(id) { graph.library.current.animation(id) }
    var name by rememberSaveable { mutableStateOf(original?.name ?: "Animación ${graph.library.current.animations.size + 1}") }
    var frames by remember { mutableStateOf(original?.frames ?: emptyList()) }
    var loop by rememberSaveable { mutableStateOf(original?.loop ?: true) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf<PickMode?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val valid = frames.filter { lib.sprite(it.spriteId) != null }
    val resolved = valid.map { lib.sprite(it.spriteId)!!.sprite to it.durationMs }
    val dirty = original == null && frames.isNotEmpty() || original != null && (frames != original.frames || name != original.name || loop != original.loop)
    if (selected > frames.lastIndex) selected = frames.lastIndex.coerceAtLeast(0)

    fun save() {
        graph.library.saveAnimation(Animation(original?.id ?: newId(), name.ifBlank { "Sin nombre" }, valid, loop))
        onClose()
    }

    fun edit(transform: (MutableList<Frame>) -> Unit) {
        frames = frames.toMutableList().also(transform)
    }

    BackHandler { if (dirty) confirmExit = true else onClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "Nueva animación" else "Editar animación") },
                navigationIcon = { IconButton(onClick = { if (dirty) confirmExit = true else onClose() }) { Ico(R.drawable.ic_back, "Volver") } },
                actions = {
                    if (original != null) IconButton(onClick = { confirmDelete = true }) { Ico(R.drawable.ic_delete, "Borrar") }
                    TextButton(onClick = ::save, enabled = valid.isNotEmpty()) { Text("Guardar") }
                },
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
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                AnimatedMatrix(resolved, Modifier.fillMaxWidth().padding(8.dp), playing = playing, loop = loop)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { playing = !playing }) { Text(if (playing) "Pausar vista previa" else "Reproducir") }
                FilledTonalButton(onClick = { graph.player.previewAnimation(name, resolved, loop) }, enabled = resolved.isNotEmpty()) { Text("Probar en las gafas") }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Repetir en bucle")
                    Text(
                        if (loop) "Se repite sin parar." else "Se reproduce una vez y se queda en el último fotograma (como el modo killer).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = loop, onCheckedChange = { loop = it })
            }
            Text("Fotogramas (${frames.size})", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(frames) { i, f ->
                    val sprite = lib.sprite(f.spriteId)
                    OutlinedCard(
                        onClick = { selected = i },
                        border = if (i == selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else CardDefaults.outlinedCardBorder(),
                    ) {
                        Column(Modifier.width(104.dp).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            LedMatrix(sprite?.sprite, Modifier.fillMaxWidth(), glow = false)
                            Text("${i + 1} · ${f.durationMs} ms", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                item {
                    OutlinedCard(onClick = { picking = PickMode.Add }) {
                        Box(Modifier.width(104.dp).height(64.dp), contentAlignment = Alignment.Center) { Ico(R.drawable.ic_add, "Añadir fotograma") }
                    }
                }
            }

            if (frames.isNotEmpty()) {
                val f = frames[selected]
                SectionCard(title = "Fotograma ${selected + 1}: ${lib.sprite(f.spriteId)?.name ?: "(borrado)"}") {
                    Text("Duración: ${f.durationMs} ms")
                    Slider(
                        value = f.durationMs.toFloat(),
                        onValueChange = { v -> edit { it[selected] = f.copy(durationMs = (v / 50).toInt() * 50) } },
                        valueRange = 50f..3000f,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToolChip(R.drawable.ic_left, "Mover", enabled = selected > 0) {
                            edit { it.add(selected - 1, it.removeAt(selected)) }
                            selected--
                        }
                        ToolChip(R.drawable.ic_right, "Mover", enabled = selected < frames.lastIndex) {
                            edit { it.add(selected + 1, it.removeAt(selected)) }
                            selected++
                        }
                        ToolChip(R.drawable.ic_copy, "Duplicar") {
                            edit { it.add(selected + 1, f) }
                            selected++
                        }
                        ToolChip(R.drawable.ic_swap, "Cambiar sprite") { picking = PickMode.Replace }
                        ToolChip(R.drawable.ic_delete, "Quitar") { edit { it.removeAt(selected) } }
                        ToolChip(R.drawable.ic_cycle, "Esta duración a todos") { edit { l -> l.replaceAll { it.copy(durationMs = f.durationMs) } } }
                    }
                }
            }
            Text(
                "Las gafas no guardan animaciones propias: el móvil envía cada fotograma (≈0,3 s por envío). " +
                    "Duraciones más cortas irán más lentas de lo indicado.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    picking?.let { mode ->
        SpritePickerSheet(
            sprites = lib.sprites,
            onDismiss = { picking = null },
            onNewSprite = {
                picking = null
                onNewSprite()
            },
            onPick = { sprite ->
                if (mode == PickMode.Add) {
                    val ms = frames.lastOrNull()?.durationMs ?: 300
                    edit { it.add(Frame(sprite.id, ms)) }
                    selected = frames.lastIndex
                } else {
                    edit { it[selected] = it[selected].copy(spriteId = sprite.id) }
                }
                picking = null
            },
        )
    }
    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("¿Guardar los cambios?") },
            confirmButton = { TextButton(onClick = ::save, enabled = valid.isNotEmpty()) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = onClose) { Text("Descartar") } },
        )
    }
    if (confirmDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar «${original.name}»?") },
            text = { Text("Los sprites que usa no se borran.") },
            confirmButton = {
                TextButton(onClick = {
                    graph.library.deleteAnimation(original.id)
                    onClose()
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun SpritePickerSheet(sprites: List<SpriteItem>, onDismiss: () -> Unit, onPick: (SpriteItem) -> Unit, onNewSprite: (() -> Unit)? = null) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Elige un sprite", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (onNewSprite != null) TextButton(onClick = onNewSprite) { Text("Dibujar uno nuevo") }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(120.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(sprites, key = { it.id }) { s ->
                Card(onClick = { onPick(s) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    LedMatrix(s.sprite, Modifier.fillMaxWidth().padding(6.dp), glow = false)
                    Text(s.name, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
