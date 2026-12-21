# VoxNote

> **Escucha la clase. Quédate con lo importante.**

Aplicación de escritorio, de código abierto y **100 % local**, que transcribe clases (audio o video, o en vivo con el micrófono) con Whisper y genera resúmenes, apuntes y preguntas de repaso con IA local. El audio, el texto y la IA nunca salen de tu computadora.

![Recorrido por VoxNote](docs/design/demo.gif)

## Descargar

Desde [Releases](https://github.com/isidro-fco/VoxNote/releases):

- **Windows 10/11 (64 bits):** `VoxNote-1.2.1.msi`. Trae todo lo necesario (Java, motores, FFmpeg, yt-dlp y Deno).
- **Ubuntu 24.04 y derivadas** (Zorin OS 18, Linux Mint 22, Pop!_OS 24.04): `voxnote_1.2.1_amd64.deb`. Se instala con `sudo apt install ./voxnote_1.2.1_amd64.deb`, que también instala FFmpeg.

Los modelos se descargan desde la app la primera vez.

¿Cómo se usa? Lee el **[Manual de usuario](docs/manual/README.md)**.

## Qué hace

- **Transcribe** archivos de audio o video, un **enlace** de YouTube u otro sitio, o la clase **en vivo** con el texto apareciendo unos 2 s después de cada frase.
- **Traduce al español** clases en otros idiomas con la misma IA local, con el original y la traducción lado a lado.
- **Texto sincronizado:** clic en un párrafo y el audio salta a ese momento.
- **Marcadores**, incluido «Viene en el examen», y **notas** ancladas a un minuto.
- **Resumen** con puntos clave, términos y tareas, y **repaso** con tarjetas de preguntas, cada uno ligado a su minuto.
- **Búsqueda** en todas las clases, sin importar tildes.
- **Exporta** a PDF de apuntes, Word, TXT y subtítulos SRT.
- Funciona **sin internet** después de descargar los modelos (solo los enlaces necesitan conexión), con la tarjeta gráfica (Vulkan) o solo con el procesador.

| Clase transcrita | Resumen | Clase en vivo |
|---|---|---|
| ![Clase](docs/design/screens/lesson-1300.png) | ![Resumen](docs/design/screens/summary-1300.png) | ![En vivo](docs/design/screens/live-1300.png) |

## Estado

**v1.2.1 para Windows y Ubuntu** (ver [`CHANGELOG.md`](CHANGELOG.md) y [`ROADMAP.md`](ROADMAP.md)).

| Fase | Qué trae | Estado |
|---|---|---|
| 0 | Fundaciones: build, CI, contratos, cuadrícula Bootstrap, tema | Hecha |
| 1 | Transcripción de punta a punta | Hecha |
| 2 | Pantalla Clase transcrita | Hecha |
| 3 | Aceleración con la gráfica y catálogo de modelos | Hecha; metas con gráfica sin medir |
| 4 | Resumen y repaso con IA | Hecha; meta de tiempo sin medir con gráfica |
| 5 | Grabación en vivo | Hecha, sin la ruta NPU (OpenVINO) |
| 6 | v1 completa: exportar, búsqueda, marcadores, primer arranque | Hecha |
| 7 | Instalador MSI y lanzamiento v1.0 | Hecha; falta la prueba en Windows 11 limpio |
| 8 | v1.1 para Ubuntu: `.deb`, rutas XDG y carpeta de datos movible | Hecha; falta instalar el `.deb` en el equipo real |
| v1.2 | Clases desde un enlace (yt-dlp) y traducción al español con la IA local (ADR-020) | Hecha; falta medir la traducción en el Ultra 5 |

## Compilar

Requisitos: Git, un JDK para lanzar Gradle (el JDK 25 se descarga solo), y para los motores CMake ≥ 3.25, Ninja y un compilador C++20 (MSVC 2022 en Windows, GCC 13+ en Linux).

```bash
git clone --recurse-submodules --shallow-submodules git@github.com:isidro-fco/VoxNote.git
cd VoxNote

# Motores (C++)
cd engines
cmake --preset linux-cpu-release && cmake --build --preset linux-cpu-release && ctest --preset linux-cpu-release
cmake --preset linux-llm-cpu-release && cmake --build --preset linux-llm-cpu-release
cd ..

# App (Java 25 + JavaFX 25)
./gradlew :app:run
./gradlew :app:check

# Paquete: carpeta ejecutable o instalador (MSI en Windows, DEB en Linux)
./gradlew :app:jpackageImage
./gradlew :app:jpackageInstaller -Pvoxnote.ffmpegDir=<carpeta con ffmpeg>
```

En Windows usa los presets `windows-*`. Los detalles del empaquetado están en [`packaging/README.md`](packaging/README.md).

## Arquitectura en una línea

Interfaz en **Java 25 + JavaFX (MVC)** que habla por JSON Lines con dos motores en **C++**: `voxnote-asr` (whisper.cpp con Vulkan) y `voxnote-llm` (llama.cpp con salida limitada por JSON Schema). Datos en SQLite con FTS5. Detalles en [`ROADMAP.md`](ROADMAP.md) §4 y en [`docs/adr/`](docs/adr/).

## Contribuir

Lee [`CONTRIBUTING.md`](CONTRIBUTING.md). El proyecto sigue el [Código de conducta](CODE_OF_CONDUCT.md).

## Licencia

Código bajo [MIT](LICENSE). Componentes de terceros y sus licencias en [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md). Los modelos de IA se descargan aparte, con licencia MIT o Apache-2.0, y nunca se incluyen en el repositorio ni en el instalador.
