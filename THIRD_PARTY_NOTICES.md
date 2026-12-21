# Avisos de terceros

VoxNote se distribuye bajo la licencia MIT (ver `LICENSE`). Incluye o usa los componentes de terceros de esta lista, cada uno bajo su propia licencia.

En la app instalada, el **texto íntegro** de cada licencia está en la carpeta `legal/` de la instalación (`C:\Program Files\VoxNote\legal\` en Windows):

- `legal/licenses/`: textos completos de Apache-2.0, LGPL-2.1, GPL-2.0 con Classpath Exception, MIT de whisper.cpp y de llama.cpp, y SIL OFL 1.1 de las dos fuentes.
- `legal/java/<librería>/META-INF/`: el `LICENSE` y el `NOTICE` que trae cada librería Java.
- `ffmpeg/LICENSE-ffmpeg.txt` y `ffmpeg/SOURCE.txt`: licencia de FFmpeg y de dónde sale su código.
- `yt-dlp/LICENSE` y `yt-dlp/THIRD_PARTY_LICENSES.txt`: licencia de yt-dlp y las de los componentes que trae su ejecutable.
- `runtime/legal/`: licencias del runtime de Java (OpenJDK).

## Incluidos en el instalador

| Componente | Versión | Licencia | Texto en la instalación | Uso |
|---|---|---|---|---|
| Runtime de Java (Eclipse Temurin / OpenJDK, recortado con `jlink`) | 25 | GPL-2.0 con Classpath Exception | `runtime/legal/java.base/LICENSE` | Ejecuta la app |
| OpenJFX (JavaFX) | 25.0.5 | GPL-2.0 con Classpath Exception | `legal/licenses/GPL-2.0-with-classpath-exception.txt` | Interfaz y reproductor |
| BootstrapFX | 0.4.0 | MIT | `legal/java/bootstrapfx-core-0.4.0/` | Clases de componentes estilo Bootstrap |
| Jackson (core, databind, annotations) | 2.23 | Apache-2.0 | `legal/java/jackson-*/` | JSON del protocolo y configuración |
| SQLite JDBC (xerial), con SQLite | 3.55.0.0 | Apache-2.0 (SQLite: dominio público) | `legal/licenses/Apache-2.0.txt` | Base de datos |
| SLF4J | 2.0.20 | MIT | `legal/java/slf4j-api-2.0.20/` | Logs |
| Logback | 1.6.10 | EPL-1.0 o LGPL-2.1; VoxNote la usa bajo **LGPL-2.1** | `legal/licenses/LGPL-2.1.txt` | Logs |
| Apache PDFBox, FontBox y PDFBox-IO | 3.0.8 | Apache-2.0 | `legal/java/pdfbox-3.0.8/` y vecinos | Exportar «PDF de apuntes» |
| Apache Commons Logging | 1.4.0 | Apache-2.0 | `legal/java/commons-logging-1.4.0/` | Dependencia de PDFBox |
| Plus Jakarta Sans | — | SIL OFL 1.1 | `legal/licenses/OFL-PlusJakartaSans.txt` | Tipografía |
| JetBrains Mono | — | SIL OFL 1.1 | `legal/licenses/OFL-JetBrainsMono.txt` | Tiempos y códigos |
| whisper.cpp (con ggml) | v1.9.6 | MIT | `legal/licenses/MIT-whisper.cpp.txt` | Motor de transcripción `voxnote-asr` |
| llama.cpp (con ggml) | b13537 | MIT | `legal/licenses/MIT-llama.cpp.txt` | Motor de resúmenes `voxnote-llm` |
| nlohmann/json | 3.12.0 | MIT | Encabezado de la licencia en su código, compilado dentro de los motores | JSON en los motores |
| FFmpeg (compilación LGPL de BtbN/FFmpeg-Builds, sin componentes GPL; binario aparte) | 8.1.4 | LGPL-2.1 o posterior | `ffmpeg/LICENSE-ffmpeg.txt` | Convertir audio y video |
| Deno (ejecutable independiente; binario aparte) | 2.9.9 | MIT | `yt-dlp/LICENSE-deno.md` | Resolver los desafíos de YouTube para yt-dlp (v1.2.1, ADR-020) |
| yt-dlp (ejecutable independiente; binario aparte) | 2026.12.12 | Unlicense; trae Python (PSF-2.0) y otras librerías, cada una con su licencia; en Linux incluye GNU Readline (GPL-3.0) | `yt-dlp/LICENSE` y `yt-dlp/THIRD_PARTY_LICENSES.txt` | Bajar el audio de un enlace (v1.2, ADR-020) |

### yt-dlp y sus componentes

VoxNote no enlaza yt-dlp: ejecuta su binario como un programa aparte, igual que FFmpeg (ADR-020). El ejecutable de yt-dlp empaqueta Python y varias librerías; sus licencias completas vienen en `yt-dlp/THIRD_PARTY_LICENSES.txt`, y el código de cada componente está en su proyecto original (los mantenedores de yt-dlp lo entregan si se les pide, según indica ese archivo). La versión y el SHA-256 del binario incluido están en `.github/workflows/release.yml`. "Actualizar descargador" en Configuración guarda una copia más nueva en la carpeta de datos (`tools/`).

### FFmpeg y la LGPL

VoxNote no enlaza FFmpeg: ejecuta `ffmpeg.exe` como un programa aparte (ADR-007). Puedes reemplazar ese archivo por otra compilación de FFmpeg y VoxNote la usará. El código fuente de FFmpeg está en <https://github.com/FFmpeg/FFmpeg> (rama `release/8.1`) y la receta de la compilación exacta en <https://github.com/BtbN/FFmpeg-Builds>. La URL y el SHA-256 del binario incluido están en `.github/workflows/release.yml`.

### Logback y la LGPL

Logback va como librería aparte (`logback-classic-1.6.10.jar`, `logback-core-1.6.10.jar`) dentro de `app/mods/`, y se puede reemplazar por otra versión compatible.

## No incluidos en la v1.0

| Componente | Licencia | Estado |
|---|---|---|
| OpenVINO / OpenVINO GenAI (componente opcional «Aceleración con NPU Intel») | Apache-2.0 | El motor todavía no tiene la ruta NPU (ADR-016), así que el instalador de la v1.0 no trae este componente (ADR-018). |

## Solo para desarrollo y pruebas (no se distribuyen)

JUnit 6 (EPL-2.0), AssertJ (Apache-2.0), ArchUnit (Apache-2.0), TestFX y Monocle (EUPL-1.1 / GPL-2.0 con Classpath Exception), json-schema-validator (Apache-2.0), Catch2 (BSL-1.0), Spotless y Google Java Format (Apache-2.0), WiX Toolset (MS-RL, solo para construir el MSI).

## Modelos de IA

Los modelos **no** van en el instalador ni en el repositorio. Se descargan desde Configuración con permiso explícito; la app muestra la licencia antes de descargar y revisa el SHA-256 (ADR-009).

| Modelo | Licencia | Uso |
|---|---|---|
| Whisper base, small y large-v3-turbo (ggml, cuantizados) | MIT | Transcripción |
| Silero VAD v6.2.0 | MIT | Detectar voz y saltar silencios |
| Qwen3 4B Instruct 2507 (GGUF Q4_K_M) | Apache-2.0 | Resumen y repaso |
