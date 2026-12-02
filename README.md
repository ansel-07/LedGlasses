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

> Estado: en desarrollo.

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

Requiere Android 13+ (probada en Android 16).
