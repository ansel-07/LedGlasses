@file:OptIn(ExperimentalMaterial3Api::class)

package dev.ledglasses.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ledglasses.AppGraph
import dev.ledglasses.R
import dev.ledglasses.ui.components.Ico
import dev.ledglasses.ui.screens.AnimationEditorScreen
import dev.ledglasses.ui.screens.AnimationsScreen
import dev.ledglasses.ui.screens.CycleScreen
import dev.ledglasses.ui.screens.GlassesScreen
import dev.ledglasses.ui.screens.NEW_ID
import dev.ledglasses.ui.screens.SettingsScreen
import dev.ledglasses.ui.screens.SpriteEditorScreen
import dev.ledglasses.ui.screens.SpritesScreen

private enum class Tab(val label: String, @DrawableRes val icon: Int) {
    Glasses("Gafas", R.drawable.ic_glasses),
    Sprites("Sprites", R.drawable.ic_grid),
    Animations("Animaciones", R.drawable.ic_movie),
    Cycle("Ciclo", R.drawable.ic_cycle),
}

/**
 * Navegación por capas: las pestañas abajo y, encima, los editores/ajustes. Así, abrir el editor
 * de sprites desde el de animaciones no destruye la animación a medio editar.
 */
@Composable
fun AppRoot(graph: AppGraph) {
    val lib by graph.library.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Glasses) }
    var editSprite by rememberSaveable { mutableStateOf<String?>(null) }
    var editAnimation by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (tab == Tab.Glasses) "LedGlasses" else tab.label) },
                    actions = { IconButton(onClick = { settings = true }) { Ico(R.drawable.ic_settings, "Ajustes") } },
                )
            },
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Ico(t.icon, null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
            floatingActionButton = {
                when (tab) {
                    Tab.Sprites -> ExtendedFloatingActionButton(
                        onClick = { editSprite = NEW_ID },
                        icon = { Ico(R.drawable.ic_add, null) },
                        text = { Text("Nuevo sprite") },
                    )
                    Tab.Animations -> ExtendedFloatingActionButton(
                        onClick = { editAnimation = NEW_ID },
                        icon = { Ico(R.drawable.ic_add, null) },
                        text = { Text("Nueva animación") },
                    )
                    else -> Unit
                }
            },
        ) { padding ->
            when (tab) {
                Tab.Glasses -> GlassesScreen(graph, lib, padding)
                Tab.Sprites -> SpritesScreen(graph, lib, padding, onEdit = { editSprite = it })
                Tab.Animations -> AnimationsScreen(graph, lib, padding, onEdit = { editAnimation = it })
                Tab.Cycle -> CycleScreen(graph, lib, padding)
            }
        }
        editAnimation?.let { id ->
            Layer { AnimationEditorScreen(graph, id, onClose = { editAnimation = null }, onNewSprite = { editSprite = NEW_ID }) }
        }
        editSprite?.let { id ->
            Layer { SpriteEditorScreen(graph, id, onClose = { editSprite = null }) }
        }
        if (settings) Layer { SettingsScreen(graph, onClose = { settings = false }) }
    }
}

/** Capa opaca a pantalla completa (Surface bloquea los toques a lo de debajo). */
@Composable
private fun Layer(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
}

private val bluetoothPermissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

/** Pide Bluetooth (imprescindible) y notificaciones (para los controles). */
@Composable
fun PermissionGate(onGranted: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    var bluetooth by remember { mutableStateOf(bluetoothPermissions.all(::granted)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        bluetooth = bluetoothPermissions.all(::granted)
    }
    val all = bluetoothPermissions + Manifest.permission.POST_NOTIFICATIONS
    LaunchedEffect(Unit) { if (!all.all(::granted)) launcher.launch(all) }
    LaunchedEffect(bluetooth) { if (bluetooth) onGranted() }

    if (bluetooth) {
        content()
    } else {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Ico(R.drawable.ic_bluetooth, null)
            Spacer(Modifier.height(16.dp))
            Text("Hace falta el permiso de «Dispositivos cercanos» para hablar con las gafas por Bluetooth.")
            Spacer(Modifier.height(16.dp))
            Button(onClick = { launcher.launch(all) }) { Text("Conceder permiso") }
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }) { Text("Abrir ajustes") }
        }
    }
}
