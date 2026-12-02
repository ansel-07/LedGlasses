# LedGlasses

App Android **100 % local** para controlar unas gafas LED Bluetooth (matriz 24 × 9) compatibles con la app *Funky Glasses+*.
Nace de un ejercicio de ingeniería inversa de la app oficial con fines de interoperabilidad: la oficial envía telemetría
(modelo del móvil, MAC de las gafas, lista de apps instaladas…) por HTTP sin cifrar a un servidor externo, escanea
Bluetooth sin parar y tiene una interfaz tosca.

Objetivos:

- **Sin internet**: la app no declara el permiso `INTERNET`, así que Android le impide cualquier conexión de red.
- **Poco consumo** para sesiones de muchas horas: sin escaneo continuo, reconexión delegada al chip Bluetooth,
  prioridad de conexión baja cuando no hay animaciones.
- Editor de **sprites** (24 × 9, 3 niveles de brillo) y de **animaciones** a partir de sprites.
- **Ciclado** de sprites/animaciones desde una notificación visible en la pantalla de bloqueo.

> Estado: v0.2 — compila y pasa los tests; pendiente de probar con las gafas.

## Qué hace

- **Gafas**: búsqueda inicial (filtro por hardware, se para sola), reconexión automática sin escanear,
  brillo, encendido/apagado, imágenes y animaciones de fábrica.
- **Sprites**: editor táctil 24 × 9 con 3 niveles de brillo, desplazar, espejo, voltear, invertir; vista en vivo en las gafas.
  Las 11 imágenes de fábrica vienen importadas como sprites editables.
- **Animaciones**: secuencias de sprites con duración por fotograma; vista previa local y prueba en las gafas.
  El firmware no guarda animaciones propias, así que el móvil envía cada fotograma (≈ 3 fps como máximo).
- **Ciclo**: lista de sprites/animaciones/contenido de fábrica, con cambio automático cada N segundos.
- **Notificación** permanente, visible en la pantalla de bloqueo, con ⏮ ⏯ ⏭ sin necesidad de expandirla.
- **Pack de ojos para cosplay** integrado: ojos normales con rubor y parpadeo, contento ^ ^, sorpresa (anillos vacíos)
  y modo killer (X que se traza y se queda fija). Se añade una sola vez a la biblioteca, también al actualizar.
- Animaciones **en bucle o de una sola vez** (se quedan en el último fotograma).
- **Gafas simuladas** en Ajustes para probar todo sin hardware.

## Consumo de batería

| Qué | Cómo |
|---|---|
| Búsqueda | Solo al vincular, con `ScanFilter` (filtra el chip) y parada a los 15 s |
| Reconexión | `connectGatt(autoConnect = true)`: espera el chip Bluetooth, el móvil duerme |
| Intervalo de conexión | `LOW_POWER` en reposo; `BALANCED` (o `HIGH` si se activa) solo mientras hay animación |
| CPU | Wakelock parcial solo mientras se anima o cicla, siempre con expiración |
| Proceso | Servicio en primer plano `connectedDevice` para que Android no lo mate |
| Red | Ninguna: sin permiso `INTERNET` |

En HyperOS/MIUI conviene poner la app en «Sin restricciones» de batería y activar «Inicio automático».

## Protocolo (resumen)

| | |
|---|---|
| Servicio GATT | `0000fff0-0000-1000-8000-00805f9b34fb` |
| Comandos | `d44bc439-abfd-45a2-b575-925416129600` (write) |
| Datos | `d44bc439-abfd-45a2-b575-92541612960a` (write) |
| Respuestas | `d44bc439-abfd-45a2-b575-925416129601` (notify) |
| Cifrado | cada paquete = 1 bloque AES-128 de 16 bytes, clave fija |

- Comando en claro: `[n][ASCII + argumentos (n bytes)][ceros hasta 16]`, p. ej. `LEDON`, `LIGHT b`, `IMAG n`, `ANIM 20+n`, `LOOA`.
- Imagen: `DATS 02 00 48` → `DATSOK` → 5 trozos `[n ≤ 15][datos]` → `DATCP` → `DATCPOK`.
- Imagen = 72 bytes: por columna `[fila 0][filas 1–4, 2 bits][filas 5–8, 2 bits]`.

Detalles y tests con paquetes reales capturados: `app/src/main/java/dev/ledglasses/protocol/` y `app/src/test/`.

## Clave de cifrado

La clave AES **no está en este repositorio** (pertenece al fabricante). Para compilar, extráela de la librería nativa
de la app oficial (`config.arm64_v8a.apk` → `lib/arm64-v8a/libAES.so`):

```bash
python3 tools/extract_key.py ruta/a/libAES.so > secrets.properties
```

Sin ella la app compila, pero no puede hablar con las gafas (los tests de cifrado se omiten).

## Compilar

```bash
./gradlew testDebugUnitTest   # tests del protocolo
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
```

Requiere Android 13+. La release se firma con la clave de depuración local (es una app personal) y se optimiza con R8 (~2,5 MB).

## Estructura

```
protocol/  cifrado AES, comandos, Sprite (24×9) y su codificación, contenido de fábrica
ble/       GlassesLink (BLE real y simulado), escáner
data/      biblioteca local (library.json): sprites, animaciones, lista, ajustes
player/    qué se muestra: sprites, animaciones fotograma a fotograma, ciclado
service/   servicio en primer plano + notificación con controles
ui/        Jetpack Compose
```
