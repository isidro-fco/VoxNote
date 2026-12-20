# ADR-018: Instalador de Windows con jlink + jpackage, sin componente NPU en la v1.0

- **Estado:** Aceptada
- **Fecha:** 2026-12-20
- **Fase:** 7

## Contexto

La Fase 7 pide un MSI con el ícono del gato, accesos directos y un componente opcional «Aceleración NPU», además de pruebas en un Windows 11 limpio y un release `v1.0.0` con su SHA-256. Hay tres detalles técnicos:

1. **PDFBox** (y FontBox, PDFBox-IO y Commons Logging) son **módulos automáticos**, y `jlink` no los acepta.
2. La app buscaba los motores y FFmpeg en la **carpeta de trabajo**. Un acceso directo no abre la app en su carpeta de instalación.
3. El backend **OpenVINO/NPU no existe** todavía (ADR-016).

## Decisión

- **Runtime con `jlink` solo con módulos del JDK.** La lista sale de `jdeps` más los que se cargan por reflexión o se declaran en jars multi-release: `java.sql.rowset` (SQLite JDBC), `jdk.crypto.ec` (TLS de las descargas), `jdk.localedata` con `--include-locales=es,en` (fechas en español), `jdk.jfr`, `jdk.unsupported`, `jdk.charsets` y `jdk.zipfs`. JavaFX y las librerías, incluidos los módulos automáticos, van en la **ruta de módulos** de la app (`app/mods`). `jpackage --runtime-image … --module-path … --module dev.voxnote.app/…` las copia ahí sin pasar por `jlink`. No hacen falta plugins como badass-jlink ni fusionar módulos.
- **`voxnote.home`:** el lanzador pasa `-Dvoxnote.home=$APPDIR/..`. `AppHome` lo usa para encontrar `engines/` y `ffmpeg/`, que van como `--app-content`. También acepta que queden dentro de `app/`, por si cambia el formato de `jpackage`. Sin la propiedad, se usa la carpeta de trabajo, como en desarrollo.
- **Motores con el runtime estático de MSVC** (`/MT`), para que corran en un Windows limpio sin el redistribuible de VC++. Para Vulkan basta el `vulkan-1.dll` que instala el driver de la tarjeta gráfica; si no está, el motor usa el procesador.
- **FFmpeg:** compilación LGPL de BtbN, solo `ffmpeg.exe`, fijada por URL y SHA-256 en `release.yml`, con su licencia y la URL de su código en `ffmpeg/`.
- **MSI** con WiX 3.14 del runner `windows-2022`. Por máquina, en `Program Files`, con selector de carpeta, menú Inicio, acceso directo opcional y `--win-upgrade-uuid` fijo para actualizar en el mismo lugar. No es instalación por usuario porque esa iría a `%LOCALAPPDATA%\VoxNote`, que es la carpeta de **datos**: una desinstalación podría tocarla.
- **Licencias:** `legal/` dentro de la instalación trae el texto completo de cada licencia y el `LICENSE`/`NOTICE` de cada jar (`THIRD_PARTY_NOTICES.md`).
- **Registros:** `logback.xml` escribe en `<datos>/logs/voxnote.log`, un archivo por día, 7 días y 50 MB como máximo, para poder adjuntarlo a un *issue*.
- **Sin componente «Aceleración NPU» en la v1.0.** Un componente vacío confundiría. Para agregarlo hace falta un `main.wxs` propio en `--resource-dir` con una *Feature* opcional que instale el runtime de OpenVINO junto a un `voxnote-asr` compilado con `WHISPER_OPENVINO`. Se hará cuando exista ese backend.
- **Release:** `.github/workflows/release.yml` construye los motores con Vulkan, corre `:app:check`, arma el MSI, lo **instala en silencio en el runner**, prueba `voxnote-asr --version`, `voxnote-llm --version` y `ffmpeg -version` desde `Program Files`, lo desinstala y revisa que no queden archivos. Con un tag `v*` publica el release con el MSI, su `.sha256` y las notas del `CHANGELOG.md`.

## Consecuencias

- Tamaño medido en Linux: carpeta de la app de 109 MB y `.deb` de 72 MB. El MSI debería quedar parecido, más unos 80 MB de FFmpeg.
- El MSI no está firmado: SmartScreen avisa la primera vez. La firma necesita un certificado (pendiente).
- La instalación del runner no equivale a probar en un **Windows 11 limpio con pantalla**. La lista manual está en `docs/qa/instalacion-limpia-windows.md`.
- `./gradlew :app:jpackageInstaller` en Linux produce un `.deb` (con dependencia en `ffmpeg`), que adelanta la Fase 8.
