# VoxNote

> **Escucha la clase. Quédate con lo importante.**

Aplicación de escritorio, de código abierto y **100 % local**, que transcribe clases (audio o video) con Whisper y genera resúmenes, apuntes y preguntas de repaso con IA local. El audio, el texto y la IA nunca salen de tu computadora.

![Inicio de VoxNote](docs/design/screens/main-1300.png)

## Estado

🚧 **Fase 0 — Fundaciones** (ver [`ROADMAP.md`](ROADMAP.md)). Todavía no transcribe: hay ventana, tema, cuadrícula responsiva, contratos y el esqueleto de los motores.

| Fase | Qué trae | Estado |
|---|---|---|
| 0 | Fundaciones: build, CI, contratos, cuadrícula Bootstrap, tema | En curso |
| 1 | Transcripción mínima de punta a punta | Pendiente |
| 2 | Pantalla Clase transcrita | Pendiente |
| 3 | Aceleración con la gráfica y catálogo de modelos | Pendiente |
| 4 | Resumen y repaso con IA | Pendiente |
| 5 | Grabación en vivo con NPU | Pendiente |
| 6–7 | v1.0 para Windows | Pendiente |
| 8 | v1.1 para Ubuntu | Pendiente |

## Qué hará

- Transcripción sincronizada: clic en un párrafo y el audio salta a ese momento.
- Marcadores, incluido “Viene en el examen”, y notas ancladas a un minuto.
- Resumen con puntos clave y repaso tipo tarjeta, cada uno ligado a su minuto.
- Búsqueda en todas las clases y exportación a PDF, Word, TXT y SRT.

## Compilar

Requisitos: Git, un JDK para lanzar Gradle (el JDK 25 se descarga solo), y para los motores CMake ≥ 3.25, Ninja y un compilador C++20 (MSVC 2022 en Windows, GCC 13+ en Linux).

```bash
git clone --recurse-submodules --shallow-submodules git@github.com:isidro-fco/VoxNote.git
cd VoxNote

# App (Java 25 + JavaFX 25)
./gradlew :app:run
./gradlew :app:check

# Motores (C++)
cd engines
cmake --preset linux-cpu-release        # o windows-cpu-release
cmake --build --preset linux-cpu-release
ctest --preset linux-cpu-release
./build/linux-cpu-release/asr/voxnote-asr --version
```

## Arquitectura en una línea

Interfaz en **Java 25 + JavaFX (MVC)** que habla por JSON Lines con dos motores en **C++**: `voxnote-asr` (whisper.cpp con Vulkan, OpenVINO para la NPU) y `voxnote-llm` (llama.cpp). Datos en SQLite con FTS5. Detalles en [`ROADMAP.md`](ROADMAP.md) §4 y en [`docs/adr/`](docs/adr/).

## Contribuir

Lee [`CONTRIBUTING.md`](CONTRIBUTING.md). El proyecto sigue el [Código de conducta](CODE_OF_CONDUCT.md).

## Licencia

Código bajo [MIT](LICENSE). Componentes de terceros en [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md). Los modelos de IA se descargan aparte y nunca se incluyen en el repositorio.
