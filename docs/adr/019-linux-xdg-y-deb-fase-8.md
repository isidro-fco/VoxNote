# ADR-019: Linux con rutas XDG, carpeta de datos movible y `.deb` de jpackage

- **Estado:** Aceptada
- **Fecha:** 2026-12-20
- **Fase:** 8

## Contexto

La v1.1 lleva VoxNote a Ubuntu 24.04: motores con Vulkan y CPU, rutas XDG, un `.deb` y CI para Linux. El ROADMAP §6.3 también pide que la carpeta de datos se pueda cambiar en Configuración. En Linux esto importa mucho: es común tener `/home` pequeño y otro disco para los datos, y los modelos pesan varios GB.

## Decisión

- **XDG Base Directory** (`AppPaths`):
  - Datos (clases, audio, modelos): `$XDG_DATA_HOME/voxnote` (`~/.local/share/voxnote`).
  - WAV temporales y cachés: `$XDG_CACHE_HOME/voxnote`.
  - Registros: `$XDG_STATE_HOME/voxnote/logs`.
  - Archivo de ajustes `voxnote.properties`: `$XDG_CONFIG_HOME/voxnote`.
  - Las variables vacías o relativas se ignoran, como pide la especificación.
  - En Windows todo sigue en `%LOCALAPPDATA%\VoxNote`, salvo el archivo de ajustes, que va en `%APPDATA%\VoxNote`.
  - Los WAV temporales que quedaron en `~/.local/share/voxnote/tmp` (1.0) se borran al arrancar.
- **Cambiar la carpeta de datos** (`DataFolder`):
  - Configuración solo **registra** el cambio (`data.move.to`). La copia ocurre en el **siguiente arranque**, antes de abrir la base de datos, para que nada esté escribiendo mientras tanto.
  - Copia todo, compara los bytes copiados, apunta `data.dir` a la carpeta nueva y solo después borra la vieja.
  - Si algo falla, borra la copia a medias, los datos se quedan donde estaban y la app lo avisa.
  - Si eliges una carpeta con archivos, los datos van a una subcarpeta `voxnote` dentro de ella.
  - Rechaza la misma carpeta, una carpeta dentro de la actual (o que la contenga), una carpeta sin permiso de escritura y una sin espacio suficiente.
  - En Windows los registros en uso se quedan en `%LOCALAPPDATA%\VoxNote\logs`.
- **Abrir la carpeta** con `xdg-open` en Linux y `explorer.exe` en Windows (servicio del Model, no del Controller). `java.awt.Desktop` falla en sesiones Wayland y con runtimes recortados.
- **`.deb`** con `jpackage`:
  - Se instala en `/opt/voxnote`.
  - Depende de `ffmpeg`, `libgtk-3-0t64 | libgtk-3-0` y `libgl1`, además de lo que `jpackage` detecta en los binarios. JavaFX carga GTK y OpenGL desde sus jars, así que `jpackage` no los ve solo.
  - Lleva un `.desktop` propio con `StartupWMClass=dev.voxnote.VoxNoteApp` (medido con `xprop`), para que el dock agrupe la ventana bajo el ícono del gato. Usa las categorías Education y AudioVideo.
- **FFmpeg del sistema** en Linux, no incluido: Ubuntu lo trae en sus repositorios y así recibe las actualizaciones de seguridad de la distribución.
- **Motores:** el release compila `linux-vulkan-release` y `linux-llm-vulkan-release`. `libvulkan1` entra como dependencia y, sin driver Vulkan, el motor usa el procesador. La **NPU** queda fuera: el backend OpenVINO no existe (ADR-016) y el driver de la NPU Intel para Linux no está en los repositorios de Ubuntu 24.04.
- **CI:** el job `deb` de `release.yml` compila, corre las pruebas, instala el `.deb` con `apt` en un Ubuntu 24.04 limpio, prueba los motores y el `.desktop`, desinstala y saca el SHA-256. El release publica el MSI y el DEB juntos.

## Consecuencias

- El `.deb` (72 MB) solo instala en Ubuntu 24.04 o derivadas (Zorin 18, Mint 22, Pop!_OS 24.04), por los paquetes `t64`. Para otras distribuciones haría falta Flatpak o AppImage (pendiente).
- El campo `Maintainer` del `.deb` sale como `VoxNote <Unknown>` hasta que se defina un correo de contacto del proyecto (`--linux-deb-maintainer`).
- Probado en Zorin OS 18.2 (base Ubuntu 24.04), en un i3-1115G4: rutas XDG en la app empaquetada, micrófono real con PipeWire (`MicCaptureIT`: 3 s grabados en 3.16 s, −14.6 dBFS), transcripción real, resumen y en vivo (fases 1 a 5). Instalar el `.deb` con `apt` necesita `sudo` y queda en la lista de `docs/qa/instalacion-limpia-linux.md`.
