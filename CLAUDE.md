# CLAUDE.md — reglas del proyecto VoxNote

Reglas para todos los agentes (sesión principal y subagentes de `.claude/agents/`). El plan completo está en `ROADMAP.md`.

## Antes de empezar una tarea

- Lee la sección del `ROADMAP.md` que toca la tarea y el ADR relacionado en `docs/adr/`.
- **Contratos primero:** ningún agente implementa un mensaje IPC, una salida del LLM ni una tabla que no exista en `contracts/` o en `app/src/main/resources/dev/voxnote/db/migrations/`. Si falta, pídelo al agente `arquitecto`.
- **Propiedad de carpetas:** cada agente edita solo sus carpetas (ROADMAP §12.2). Si necesitas un cambio fuera de ellas, pídelo al agente líder.

## Commits y ramas

- Un commit por funcionalidad terminada, con el formato `tipo:descripcion` en español y minúsculas, sin espacio después de los dos puntos. Tipos: `feat`, `fix`, `refactor`, `style`, `docs`, `test`, `build`, `ci`, `chore`, `perf`. Ejemplo: `feat:traduccion con ia`.
- **Nunca** agregues líneas `Co-Authored-By` ni firmas de herramientas en commits o PR.
- Ramas `feat/<fase>-<tarea>`. PR pequeños (< 400 líneas cuando se pueda). `main` solo recibe PR aprobados por Issi (squash merge).

## Código

- Código y comentarios en **inglés**; textos de la interfaz y documentación de usuario en **español de México**, con tildes.
- Java: formato con Spotless (Google Java Format). `./gradlew :app:spotlessApply` antes de hacer commit.
- C++: C++20, `engines/.clang-format` (Google, 100 columnas).
- MVC estricto (ROADMAP §5.1), verificado con ArchUnit:
  - `model` no importa `view` ni `controller` ni toca nodos JavaFX.
  - `view` solo se enlaza a `model/state`; nunca llama servicios, repositorios ni procesos.
  - `controller` llama servicios; nada de SQL ni `ProcessBuilder`.
- Interfaz: Bootstrap obligatorio (ROADMAP §10.8). Cada pantalla se arma con `BsContainer`/`BsRow`/`BsCol` y clases de BootstrapFX. Sin anchos fijos en columnas de contenido. **Prohibido el blanco puro**: usa los tokens de `css/tokens.css`.
- Las fuentes SemiBold/ExtraBold se registran como familias propias: usa `-fx-font-family: "Plus Jakarta Sans ExtraBold"` (y su `> .text`), no `-fx-font-weight: 800`.
- Nada de red en tiempo de ejecución, salvo en `ModelManager` y en la descarga de un enlace que pega el usuario (`YtDlpDownloader`, ADR-020).
- Prohibido subir pesos de modelos, audios privados o secretos.

## Comandos

| Qué | Comando |
|---|---|
| Ejecutar la app | `./gradlew :app:run` |
| Pruebas de la app (ArchUnit, TestFX sin pantalla, contratos) | `./gradlew :app:check` |
| Capturas en los 6 anchos | `./gradlew :app:test --tests dev.voxnote.ScreenshotsTest` → `app/build/screens/` |
| Motores (Linux) | `cd engines && cmake --preset linux-cpu-debug && cmake --build --preset linux-cpu-debug && ctest --preset linux-cpu-debug` |
| Motores (Windows) | `cd engines && cmake --preset windows-cpu-release && cmake --build --preset windows-cpu-release` |
| Motor de IA de estudio (Linux; árbol propio, ADR-003) | `cd engines && cmake --preset linux-llm-cpu-release && cmake --build --preset linux-llm-cpu-release && ctest --preset linux-llm-cpu-release` |
| Submódulos | `git submodule update --init --depth 1` |
| Prueba de punta a punta con el motor real (opcional) | `./gradlew :app:test --tests '*RealPipelineIT' -Dvoxnote.it.media=/ruta/clase.mp4` |
| Reproducción real con MediaPlayer (opcional) | `./gradlew :app:test --tests '*FxAudioPlayerIT' -Dvoxnote.it.media=/ruta/clase.mp4` |
| Descarga real de un modelo con pausa y reanudación (opcional, usa red) | `./gradlew :app:test --tests '*ModelDownloadIT' -Dvoxnote.it.download=true` |
| Resumen y repaso con los motores reales (opcional, ~10 min en un i3) | `./gradlew :app:test --tests '*StudyAiRealIT' -Dvoxnote.it.media=/ruta/clase.mp4 [-Dvoxnote.it.context=6144]` → `app/build/reports/study.md` |
| Grabación en vivo con el motor real, a ritmo de micrófono (opcional, tarda lo que el audio) | `./gradlew :app:test --tests '*LiveRealIT' -Dvoxnote.it.media=/ruta/clase.mp4 [-Dvoxnote.it.minutes=30]` → `app/build/reports/live.md` |
| Descarga real de un enlace con yt-dlp (opcional, usa red) | `./gradlew :app:test --tests '*YtDlpRealIT' -Dvoxnote.it.link=<url> [-Dvoxnote.ytdlp=<bin>]` |
| Enlace → transcripción → traducción con los motores reales (opcional, usa red) | `./gradlew :app:test --tests '*LinkTranslationRealIT' -Dvoxnote.it.translate=true -Dvoxnote.it.link=<url> [-Dvoxnote.ytdlp=<bin>] [-Dvoxnote.it.context=4096]` → `app/build/reports/translation.md` |
| Micrófono real (opcional) | `./gradlew :app:test --tests '*MicCaptureIT' -Dvoxnote.it.mic=true` |
| App empaquetada (carpeta ejecutable) | `./gradlew :app:jpackageImage` → `app/build/jpackage/image/VoxNote/` |
| Instalador (MSI en Windows, DEB en Linux) | `./gradlew :app:jpackageInstaller -Pvoxnote.ytdlpDir=<carpeta> [-Pvoxnote.ffmpegDir=<carpeta>]` (ver `packaging/README.md`) |
| WER con fixtures (opcional) | `python3 tools/fixtures/fetch.py && ./gradlew :app:test --tests '*FixturesWerIT' -Dvoxnote.it.fixtures=true` → `app/build/reports/wer.md` |

Para transcribir, la app busca `voxnote-asr` en `engines/build/<preset>/asr/` y, para el resumen y repaso, `voxnote-llm` en `engines/build/<preset-llm>/llm/` (o ambos en `-Dvoxnote.engines=<carpeta>`). Los prompts del LLM viven en `app/src/main/resources/dev/voxnote/prompts/` con versión en el nombre (`summary.v1.txt`): si cambias uno, crea `v2` y sube `Prompts.VERSION`; la versión se guarda con cada resumen. Los esquemas de salida se copian de `contracts/llm/` al construir la app. Los modelos vienen del catálogo `app/src/main/resources/dev/voxnote/models/models.json` (contrato `contracts/models/catalog.schema.json`) y se instalan en `models/<kind>/<id>/<archivo>` dentro de la carpeta de datos (`~/.local/share/voxnote` en Linux, `%LOCALAPPDATA%\VoxNote` en Windows; en Linux la caché va en `~/.cache/voxnote` y los registros en `~/.local/state/voxnote`, ADR-019; la carpeta de datos se puede mover desde Configuración), desde Configuración (descarga con SHA-256 o "Instalar desde archivo"). Un archivo copiado a mano en su carpeta se verifica con su SHA-256 antes del primer uso. Para agregar un modelo al catálogo: URL fijada a una revisión, SHA-256, tamaño y licencia MIT o Apache-2.0 (ADR-009).

El JDK 25 se descarga solo (toolchain de Gradle) si no está instalado.

## Antes de terminar

- `./gradlew :app:check` en verde; si tocaste motores, `ctest` en verde.
- Si cambiaste la interfaz, revisa las capturas de `app/build/screens/`.
- Reporta: archivos cambiados, pruebas corridas y pendientes.
