@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package dev.ledglasses.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import dev.ledglasses.AppGraph
import dev.ledglasses.R
import dev.ledglasses.data.LibraryState
import dev.ledglasses.data.PlaylistEntry
import dev.ledglasses.data.SpriteItem
import dev.ledglasses.data.newId
import dev.ledglasses.protocol.Sprite
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.components.LedMatrix
import dev.ledglasses.ui.components.ToolChip
import kotlinx.coroutines.delay

const val NEW_ID = "new"

@Composable
fun SpritesScreen(graph: AppGraph, lib: LibraryState, padding: PaddingValues, onEdit: (String) -> Unit) {
    if (lib.sprites.isEmpty()) {
        EmptyHint(padding, "Aún no hay sprites. Crea uno con el botón +.")
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.padding(padding),
        contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(lib.sprites, key = { it.id }) { item ->
            Card(
                onClick = { onEdit(item.id) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                LedMatrix(item.sprite, Modifier.fillMaxWidth().padding(10.dp), glow = false)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)) {
                    Text(item.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    IconButton(onClick = { graph.player.show(PlaylistEntry.UserSprite(item.id)) }) {
                        Ico(R.drawable.ic_play, "Mostrar en las gafas")
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyHint(padding: PaddingValues, text: String) {
    Column(Modifier.fillMaxSize().padding(padding).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val brushes = listOf("Borrar", "Tenue", "Medio", "Fuerte")

@Composable
fun SpriteEditorScreen(graph: AppGraph, id: String, onClose: () -> Unit) {
    val original = remember(id) { graph.library.current.sprite(id) }
    var name by rememberSaveable { mutableStateOf(original?.name ?: "Sprite ${graph.library.current.sprites.size + 1}") }
    var sprite by remember { mutableStateOf(original?.sprite ?: Sprite()) }
    var brush by rememberSaveable { mutableIntStateOf(3) }
    var live by rememberSaveable { mutableStateOf(false) }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val dirty = original == null && !sprite.isEmpty || original != null && (sprite != original.sprite || name != original.name)

    fun save() {
        graph.library.saveSprite(SpriteItem(original?.id ?: newId(), name.ifBlank { "Sin nombre" }, sprite))
        onClose()
    }

    BackHandler { if (dirty) confirmExit = true else onClose() }
    LaunchedEffect(sprite, live) {
        if (live) {
            delay(200) // agrupa trazos rápidos en un solo envío
            graph.player.preview(sprite, name)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "Nuevo sprite" else "Editar sprite") },
                navigationIcon = { IconButton(onClick = { if (dirty) confirmExit = true else onClose() }) { Ico(R.drawable.ic_back, "Volver") } },
                actions = {
                    if (original != null) IconButton(onClick = { confirmDelete = true }) { Ico(R.drawable.ic_delete, "Borrar") }
                    TextButton(onClick = ::save) { Text("Guardar") }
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
                LedMatrix(sprite, Modifier.fillMaxWidth().padding(8.dp), onPaint = { x, y -> sprite = sprite.with(x, y, brush) })
            }
            Text("Pincel", style = MaterialTheme.typography.titleSmall)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                brushes.forEachIndexed { i, label ->
                    SegmentedButton(selected = brush == i, onClick = { brush = i }, shape = SegmentedButtonDefaults.itemShape(i, brushes.size)) {
                        Text(label)
                    }
                }
            }
            Text("Herramientas", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolChip(R.drawable.ic_left, "Izquierda") { sprite = sprite.shifted(-1, 0) }
                ToolChip(R.drawable.ic_right, "Derecha") { sprite = sprite.shifted(1, 0) }
                ToolChip(R.drawable.ic_up, "Arriba") { sprite = sprite.shifted(0, -1) }
                ToolChip(R.drawable.ic_down, "Abajo") { sprite = sprite.shifted(0, 1) }
                ToolChip(R.drawable.ic_mirror, "Espejo") { sprite = sprite.mirrored() }
                ToolChip(R.drawable.ic_swap, "Voltear") { sprite = sprite.flipped() }
                ToolChip(R.drawable.ic_invert, "Invertir") { sprite = sprite.inverted() }
                ToolChip(R.drawable.ic_clear, "Limpiar") { sprite = Sprite() }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ver en las gafas mientras dibujo")
                    Text("Cada cambio se envía (≈0,3 s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = live, onCheckedChange = { live = it })
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("¿Guardar los cambios?") },
            confirmButton = { TextButton(onClick = ::save) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = onClose) { Text("Descartar") } },
        )
    }
    if (confirmDelete && original != null) {
        val uses = graph.library.usagesOfSprite(original.id)
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar «${original.name}»?") },
            text = { if (uses > 0) Text("Se usa en $uses animación(es): se quitará de ellas.") },
            confirmButton = {
                TextButton(onClick = {
                    graph.library.deleteSprite(original.id)
                    onClose()
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}
