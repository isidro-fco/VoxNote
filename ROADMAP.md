# VoxNote — Roadmap del proyecto

> **Escucha la clase. Quédate con lo importante.**
> Aplicación de escritorio, de código abierto y 100% local, que transcribe clases (audio o video) con Whisper y genera resúmenes, apuntes y preguntas de repaso con IA local.

| Campo | Valor |
|---|---|
| Autor | Isidro Francisco Pérez Paz (Issi) |
| Estado | Planeación — v0 |
| Licencia del código | MIT (ver §15) |
| Plataforma v1 | Windows 11 x64 |
| Plataforma v1.1 | Ubuntu 24.04 LTS x64 |
| Lenguajes | Java (interfaz y lógica) + C++ (motores de IA) |
| Patrón de la app | MVC |
| Equipo de desarrollo | Subagentes de Claude Code coordinados por un agente líder, con Issi como dueño del producto |
| Diseño de referencia | Lienzo “VoxNote — interfaz” (3 pantallas: Logo y paleta, Inicio, Clase transcrita) |

---

## Índice

1. [Qué es VoxNote](#1-qué-es-voxnote)
2. [Alcance de la v1](#2-alcance-de-la-v1)
3. [Hardware objetivo y requisitos](#3-hardware-objetivo-y-requisitos)
4. [Arquitectura general](#4-arquitectura-general)
5. [La aplicación Java en MVC](#5-la-aplicación-java-en-mvc)
6. [Modelo de datos](#6-modelo-de-datos)
7. [Protocolo entre Java y los motores](#7-protocolo-entre-java-y-los-motores)
8. [Motores en C++](#8-motores-en-c)
9. [Flujos de la aplicación](#9-flujos-de-la-aplicación)
10. [Diseño visual](#10-diseño-visual)
11. [Rendimiento y uso de recursos](#11-rendimiento-y-uso-de-recursos)
12. [Equipo multiagente](#12-equipo-multiagente)
13. [Fases del roadmap](#13-fases-del-roadmap)
14. [Calidad y pruebas](#14-calidad-y-pruebas)
15. [Código abierto y licencias](#15-código-abierto-y-licencias)
16. [Riesgos y mitigaciones](#16-riesgos-y-mitigaciones)
17. [Registro de decisiones (ADR)](#17-registro-de-decisiones-adr)
18. [Glosario](#18-glosario)

---

## 1. Qué es VoxNote

### 1.1 El problema
Los estudiantes graban clases pero casi nunca vuelven a escucharlas: buscar “la parte donde explicó la 2FN” en una grabación de una hora es lento. Los servicios de transcripción en la nube cuestan, piden internet y suben audio que a veces es privado.

### 1.2 La solución
VoxNote convierte una grabación (o una clase en vivo) en **texto con marcas de tiempo**, organizado por **materia**, y encima construye herramientas de estudio:

- **Transcripción sincronizada:** clic en un párrafo y el audio salta a ese momento.
- **Marcadores**, incluido “Viene en el examen”.
- **Notas** ancladas a un minuto de la clase.
- **Resumen** con puntos clave y términos, cada uno ligado a su minuto.
- **Repaso** con preguntas tipo tarjeta y respuesta ligada al audio.
- **Búsqueda** en todas las clases.
- **Exportación** a PDF, Word, TXT y SRT.

### 1.3 Principios del producto
1. **100% local.** El audio, el texto y la IA nunca salen de la computadora. La única conexión a internet es la descarga de modelos, siempre con permiso explícito; también se pueden instalar desde un archivo.
2. **Ligera.** La interfaz consume poco para que el hardware se concentre en la IA.
3. **Hecha para estudiar**, no solo para transcribir.
4. **Usa todo el chip:** gráfica integrada, NPU y CPU, cada una para lo que mejor hace.
5. **Abierta:** código en GitHub bajo MIT.

### 1.4 Usuario principal
Estudiante universitario (por ejemplo, de la UABC) con una laptop moderna, que graba sus clases con el celular o la laptop y estudia por materia.

---

## 2. Alcance de la v1

### 2.1 Incluido en la v1.0 (Windows)
| Módulo | Qué incluye |
|---|---|
| Biblioteca | Materias (crear, renombrar, color, borrar) y clases por materia |
| Importar | Arrastrar o elegir uno o varios archivos: MP3, WAV, M4A, AAC, FLAC, OGG, OPUS, MP4, MKV, MOV, WEBM, AVI. Cola de trabajos |
| Transcripción | Whisper local con niveles Rápida / Balanceada / Máxima, idioma elegido o detectado, progreso en vivo, cancelar |
| Grabación en vivo | Micrófono → texto casi en tiempo real; marcar momentos durante la grabación |
| Clase transcrita | Reproductor (audio), onda, párrafo activo, saltos, velocidad, -10 s, buscador en la clase |
| Marcadores | Marcar o desmarcar un párrafo, etiqueta “Viene en el examen”, lista global |
| Notas | Notas ancladas a un minuto |
| Resumen (IA) | Puntos clave con minuto, términos clave, tarea mencionada |
| Repaso (IA) | 3–10 preguntas por clase, “La sabía” / “Repasar otra vez”, resultado |
| Búsqueda global | Texto completo en todas las clases y notas |
| Exportar | PDF de apuntes, DOCX, TXT, SRT |
| Configuración | Modelos instalados, dispositivo (Auto/Gráfica/NPU/CPU), carpeta de datos, idioma por defecto, atajos |
| Primer arranque | Detección de hardware, descarga o instalación de modelos, prueba rápida |

### 2.2 Fuera de la v1 (backlog)
- Vista de video sincronizada (en la v1 se reproduce solo el audio del video).
- Separar quién habla (diarización).
- Traducción.
- Sincronizar entre dispositivos o con la nube.
- App móvil.
- Editar el audio.
- Repetición espaciada con calendario (la v1 solo tiene repaso por clase).
- macOS.

### 2.3 Plataformas
- **v1.0:** Windows 11 x64.
- **v1.1:** Ubuntu 24.04 LTS x64 (Vulkan y CPU; NPU si el driver de Intel para Linux está disponible).

---

## 3. Hardware objetivo y requisitos

### 3.1 Equipo de referencia (donde se optimiza)
| Componente | Especificación | Uso en VoxNote |
|---|---|---|
| CPU | Intel Core Ultra 5 225H (Arrow Lake H, 14 núcleos: 4 P + 8 E + 2 LP-E, sin hyperthreading) | Interfaz, decodificación con FFmpeg, VAD, base de datos |
| GPU integrada | Intel Arc 130T (8 núcleos Xe) | Whisper (archivos) y LLM (resúmenes) vía Vulkan |
| NPU | Intel AI Boost, 13 TOPS INT8 | Whisper en vivo y transcripción con batería, vía OpenVINO |
| RAM | 16 GB DDR5, compartida con la GPU | Presupuesto en §11 |

### 3.2 Requisitos mínimos (modo CPU)
- CPU x64 con AVX2 y 8 GB de RAM.
- 4 GB libres en disco más el espacio de las clases.
- Windows 10 22H2 o superior.

### 3.3 Requisitos recomendados
- GPU con Vulkan 1.3 (Intel Arc/Iris Xe, AMD Radeon, NVIDIA).
- 16 GB de RAM.
- NPU Intel (Core Ultra) opcional.

---

## 4. Arquitectura general

### 4.1 Vista de alto nivel

```mermaid
flowchart LR
  subgraph APP["VoxNote (Java 25 + JavaFX) — MVC"]
    V["View<br/>FXML + CSS + controles propios"]
    C["Controller<br/>controladores FXML"]
    M["Model<br/>dominio · servicios · repositorios · estado observable"]
    V -- eventos de usuario --> C
    C -- llama servicios --> M
    M -- propiedades observables --> V
  end

  subgraph INFRA["Infraestructura Java (parte del Model)"]
    EC["EngineClient<br/>(procesos + JSON Lines)"]
    FF["FfmpegService<br/>(ProcessBuilder)"]
    MIC["MicCapture<br/>(javax.sound)"]
    DB[("SQLite + FTS5")]
  end

  M --> EC
  M --> FF
  M --> MIC
  M --> DB

  subgraph ASR["voxnote-asr.exe (C++)"]
    W1["whisper.cpp + Vulkan<br/>(Arc 130T)"]
    W2["OpenVINO GenAI<br/>WhisperPipeline (NPU)"]
    W3["whisper.cpp CPU<br/>(respaldo)"]
    VAD["VAD (Silero vía whisper.cpp)"]
  end

  subgraph LLM["voxnote-llm.exe (C++)"]
    L1["llama.cpp + Vulkan<br/>salida JSON con gramática"]
  end

  EC <-- "stdin/stdout JSON Lines" --> ASR
  EC <-- "stdin/stdout JSON Lines" --> LLM
  FF --> FFX["ffmpeg.exe (LGPL)"]
```

### 4.2 Por qué así
| Decisión | Motivo |
|---|---|
| Interfaz en Java/JavaFX y no Electron | Unos 300 MB de RAM frente a más de 500 MB; Issi ya domina Java y JavaFX |
| Motores como **procesos aparte** | Si un motor falla, la interfaz sigue viva. Se cambia de backend sin tocar Java y la memoria se libera al cerrar el proceso |
| **Dos** motores (ASR y LLM) | whisper.cpp y llama.cpp traen cada uno su copia de `ggml`; en un mismo binario chocan. Además, cerrar `voxnote-llm` al terminar libera de golpe unos 2.5 GB |
| JSON Lines por stdin/stdout | Sin puertos ni firewall, fácil de depurar y de probar con archivos |
| SQLite con FTS5 | Un solo archivo, sin servidor; búsqueda de texto completo instantánea |
| FFmpeg como binario externo | Mucho más ligero que JavaCV y cumple la licencia LGPL al no enlazarse |
| Bootstrap vía BootstrapFX + cuadrícula propia, no Bootstrap web | Bootstrap 5 es CSS para HTML y JavaFX no lo puede leer. Usarlo de verdad obligaría a meter un navegador (`WebView`) y rompería el principio de app ligera. Así se conservan las clases, los componentes y la cuadrícula responsiva de Bootstrap en JavaFX nativo |

### 4.3 Estructura del repositorio (monorepo)

```text
voxnote/
├─ app/                          # Aplicación Java (Gradle, módulo JPMS: dev.voxnote.app)
│  ├─ src/main/java/dev/voxnote/
│  │  ├─ VoxNoteApp.java         # punto de entrada JavaFX
│  │  ├─ AppContext.java         # raíz de composición (inyección manual)
│  │  ├─ model/
│  │  │  ├─ domain/              # records y enums puros (sin JavaFX)
│  │  │  ├─ repository/          # interfaces + implementación SQLite
│  │  │  ├─ service/             # casos de uso (TranscriptionService, ReviewService…)
│  │  │  ├─ engine/              # EngineClient, mensajes del protocolo, EngineSupervisor
│  │  │  ├─ media/               # FfmpegService, MicCapture, WaveformBuilder
│  │  │  ├─ jobs/                # JobQueue, Scheduler, políticas de dispositivo
│  │  │  ├─ export/              # PdfExporter, DocxExporter, SrtExporter, TxtExporter
│  │  │  └─ state/               # estado observable para las vistas (JavaFX properties)
│  │  ├─ controller/             # un controlador por vista FXML + Navigator
│  │  └─ view/
│  │     ├─ control/             # controles propios: WaveformView, TranscriptCell, Toast…
│  │     └─ layout/              # cuadrícula Bootstrap: BsContainer, BsRow, BsCol, Breakpoint, Responsive
│  ├─ src/main/resources/dev/voxnote/
│  │  ├─ fxml/                   # main.fxml, home.fxml, lesson.fxml, settings.fxml…
│  │  ├─ css/                    # orden de carga: bootstrapfx.css → tokens.css → bootstrap-theme.css → components.css → screens.css
│  │  ├─ fonts/                  # Plus Jakarta Sans, JetBrains Mono (OFL)
│  │  ├─ icons/                  # SVG paths de íconos
│  │  ├─ prompts/                # plantillas de prompts del LLM (versionadas)
│  │  └─ db/migrations/          # V001__init.sql, V002__…
│  └─ src/test/java/             # JUnit 5, TestFX, ArchUnit
├─ engines/
│  ├─ common/                    # protocolo JSON compartido (C++), utilidades de audio
│  ├─ asr/                       # voxnote-asr: whisper.cpp + OpenVINO GenAI
│  ├─ llm/                       # voxnote-llm: llama.cpp
│  ├─ third_party/               # submódulos git: whisper.cpp, llama.cpp (versiones fijadas)
│  └─ CMakeLists.txt
├─ contracts/
│  ├─ ipc/                       # JSON Schema de cada mensaje (fuente de verdad)
│  └─ llm/                       # JSON Schema de las salidas del LLM
├─ tools/
│  ├─ bench/                     # benchmarks de velocidad y precisión (WER)
│  └─ fixtures/                  # audios de prueba con transcripción de referencia
├─ docs/
│  ├─ adr/                       # decisiones de arquitectura
│  ├─ design/                    # capturas del diseño, tokens, guía de componentes
│  └─ user/                      # manual de usuario
├─ .claude/
│  ├─ agents/                    # definiciones de subagentes (§12)
│  └─ settings.json
├─ .github/workflows/            # CI: build Java, build C++, tests, release
├─ CLAUDE.md                     # reglas del proyecto para todos los agentes
├─ ROADMAP.md                    # este documento
├─ README.md · CONTRIBUTING.md · CODE_OF_CONDUCT.md · LICENSE · THIRD_PARTY_NOTICES.md
```

### 4.4 Stack tecnológico (versiones fijadas en el repo)
| Capa | Tecnología | Notas |
|---|---|---|
| Lenguaje y runtime | **JDK 25 LTS** (Temurin) | Virtual threads; `jlink` y `jpackage` |
| Interfaz | **OpenJFX 25** + FXML + CSS | |
| Bootstrap (obligatorio) | **BootstrapFX** `org.kordamp.bootstrapfx:bootstrapfx-core:0.4.0` (MIT) + **cuadrícula Bootstrap propia** (`BsContainer`/`BsRow`/`BsCol`) | Clases y componentes estilo Bootstrap, más la cuadrícula de 12 columnas con breakpoints; tema del gato encima (§10.8) |
| Build Java | Gradle (Kotlin DSL) con wrapper, plugin `org.openjfx.javafxplugin` | |
| JSON | Jackson (databind + records) | Mensajes del protocolo y configuración |
| Base de datos | `org.xerial:sqlite-jdbc` + migraciones SQL propias | FTS5 incluido en el driver |
| Logs | SLF4J + Logback | Archivo rotativo en la carpeta de datos |
| PDF | Apache PDFBox | |
| DOCX | docx4j | |
| Pruebas Java | JUnit 5, AssertJ, TestFX, ArchUnit | |
| Motores | C++20, CMake, vcpkg (nlohmann-json, Catch2) | |
| ASR | whisper.cpp (submódulo, Vulkan + CPU) y OpenVINO GenAI (NPU) | |
| LLM | llama.cpp (submódulo, Vulkan + CPU) | |
| Audio | FFmpeg (compilación LGPL, binario aparte) | |
| CI | GitHub Actions (`windows-latest`, después `ubuntu-24.04`) | |
| Instalador | `jpackage` → MSI (WiX) | |

---

## 5. La aplicación Java en MVC

### 5.1 Responsabilidades de cada capa
| Capa | Qué contiene | Qué **no** puede hacer |
|---|---|---|
| **Model** | Dominio (records), servicios (casos de uso), repositorios (SQLite), integración (motores, FFmpeg, micrófono), cola de trabajos y **estado observable** (`state/`) que las vistas escuchan | Importar clases de `view` o `controller`; tocar nodos JavaFX (`Node`, `Scene`) |
| **View** | FXML, CSS (BootstrapFX + tema), controles visuales propios y la cuadrícula Bootstrap (`view/layout`). Se enlaza (*binding*) a propiedades del estado | Llamar servicios o repositorios; tener lógica de negocio |
| **Controller** | Recibe eventos de la vista (clic, teclado, arrastrar archivo), valida, llama servicios y actualiza el estado | Hacer SQL o abrir procesos; dibujar a mano |

Estas reglas se **verifican automáticamente con ArchUnit** en cada build (§14).

### 5.2 Cómo se comunican

```mermaid
sequenceDiagram
  actor U as Usuario
  participant V as View (lesson.fxml)
  participant C as LessonController
  participant S as BookmarkService (Model)
  participant R as BookmarkRepository
  participant ST as LessonState (Model, observable)

  U->>V: clic en el ícono de marcador del párrafo 13:48
  V->>C: onToggleBookmark(segmentId)
  C->>S: toggle(lessonId, segmentId)
  S->>R: insert/delete
  R-->>S: ok
  S->>ST: actualiza bookmarks (ObservableSet)
  ST-->>V: el binding repinta el ícono y el contador
  C->>V: muestra toast "Marcador agregado en 13:48"
```

### 5.3 Estado observable (`model/state`)
- `AppState`: materia seleccionada, cola de trabajos, estado de los motores y del dispositivo, toasts.
- `HomeState`: nivel de precisión, materia e idioma elegidos, grabación activa, archivos en cola.
- `LessonState`: clase abierta, segmentos, posición de reproducción, reproduciendo o no, velocidad, consulta de búsqueda, segmentos filtrados, pestaña activa, notas, marcadores, resumen y avance del repaso.
- `SettingsState`: modelos instalados, dispositivo preferido, rutas.

Todas las actualizaciones que vienen de hilos de fondo pasan por `Platform.runLater` dentro de un `FxDispatcher` del Model. Los controladores nunca lo llaman directamente.

### 5.4 Navegación
`MainController` contiene la barra lateral y un `StackPane` central. `Navigator` (en `controller/`) carga y cachea las vistas: `home`, `lesson/{id}`, `subject/{id}`, `bookmarks`, `search?q=`, `settings` y `onboarding`.

### 5.5 Inyección de dependencias
Sin frameworks, para mantenerla ligera. `AppContext` crea repositorios, servicios y estados al arrancar, y se los pasa a los controladores con `FXMLLoader.setControllerFactory`.

### 5.6 Servicios principales (casos de uso)
| Servicio | Métodos clave |
|---|---|
| `SubjectService` | `create`, `rename`, `recolor`, `delete`, `list` |
| `ImportService` | `importFiles(List<Path>, subjectId, options)` → crea clases y encola trabajos |
| `TranscriptionService` | `start(lessonId)`, `cancel(jobId)`; recibe los segmentos en streaming |
| `LiveSessionService` | `start(subjectId, lang)`, `mark()`, `stop()` |
| `PlaybackService` | `load`, `play`, `pause`, `seek`, `setRate`, `back10` (envuelve `MediaPlayer`) |
| `BookmarkService` / `NoteService` | CRUD anclado a un segmento o a un minuto |
| `StudyAiService` | `summarize(lessonId)`, `generateQuiz(lessonId)` |
| `ReviewService` | `next`, `answer(known)`, `restart`, resultado |
| `SearchService` | `searchLesson(q)`, `searchAll(q)` (FTS5) |
| `ExportService` | `export(lessonId, format, path)` |
| `ModelManager` | `listInstalled`, `download(modelId)` con verificación SHA-256, `installFromFile`, `remove` |
| `HardwareService` | `probe()` → dispositivos disponibles, energía (batería o corriente) |

---

## 6. Modelo de datos

### 6.1 Entidades
```mermaid
erDiagram
  SUBJECT ||--o{ LESSON : contiene
  LESSON ||--o{ SEGMENT : tiene
  LESSON ||--o{ BOOKMARK : tiene
  LESSON ||--o{ NOTE : tiene
  LESSON ||--o| SUMMARY : tiene
  LESSON ||--o{ QUIZ_ITEM : tiene
  LESSON ||--o{ JOB : genera
  SEGMENT ||--o{ BOOKMARK : marca
```

### 6.2 Esquema SQLite (`V001__init.sql`)
```sql
CREATE TABLE subject (
  id INTEGER PRIMARY KEY,
  name TEXT NOT NULL UNIQUE,
  color TEXT NOT NULL,                 -- hex, de la paleta de materias
  created_at TEXT NOT NULL
);

CREATE TABLE lesson (
  id INTEGER PRIMARY KEY,
  subject_id INTEGER NOT NULL REFERENCES subject(id) ON DELETE CASCADE,
  title TEXT NOT NULL,                 -- "Clase 12 · Normalización"
  source_path TEXT,                    -- archivo original (puede ya no existir)
  audio_path TEXT NOT NULL,            -- copia de reproducción .m4a (AAC 64 kbps mono)
  peaks_path TEXT,                     -- picos de la onda precalculados (.bin)
  duration_ms INTEGER NOT NULL,
  language TEXT,                       -- es, en… o null si se detectó
  detected_language TEXT,
  model_id TEXT,                       -- modelo con que se transcribió
  device TEXT,                         -- VULKAN | NPU | CPU
  status TEXT NOT NULL,                -- QUEUED|PREPARING|TRANSCRIBING|SUMMARIZING|READY|FAILED|CANCELED
  last_position_ms INTEGER DEFAULT 0,  -- "Ibas en 12:30"
  recorded_at TEXT,
  created_at TEXT NOT NULL
);

CREATE TABLE segment (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  idx INTEGER NOT NULL,
  start_ms INTEGER NOT NULL,
  end_ms INTEGER NOT NULL,
  text TEXT NOT NULL,
  edited INTEGER NOT NULL DEFAULT 0,   -- 1 si el usuario corrigió el texto
  UNIQUE (lesson_id, idx)
);

CREATE TABLE bookmark (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  segment_id INTEGER REFERENCES segment(id) ON DELETE SET NULL,
  at_ms INTEGER NOT NULL,
  tag TEXT NOT NULL DEFAULT 'MARK',    -- MARK | EXAM
  created_at TEXT NOT NULL
);

CREATE TABLE note (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  at_ms INTEGER NOT NULL,
  text TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE summary (
  lesson_id INTEGER PRIMARY KEY REFERENCES lesson(id) ON DELETE CASCADE,
  json TEXT NOT NULL,                  -- valida contra contracts/llm/summary.schema.json
  model_id TEXT NOT NULL,
  prompt_version TEXT NOT NULL,
  created_at TEXT NOT NULL
);

CREATE TABLE quiz_item (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER NOT NULL REFERENCES lesson(id) ON DELETE CASCADE,
  question TEXT NOT NULL,
  answer TEXT NOT NULL,
  at_ms INTEGER NOT NULL,
  times_known INTEGER NOT NULL DEFAULT 0,
  times_again INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE job (
  id INTEGER PRIMARY KEY,
  lesson_id INTEGER REFERENCES lesson(id) ON DELETE CASCADE,
  kind TEXT NOT NULL,                  -- PREPARE_AUDIO | TRANSCRIBE | SUMMARIZE | QUIZ
  status TEXT NOT NULL,                -- QUEUED | RUNNING | DONE | FAILED | CANCELED
  progress REAL NOT NULL DEFAULT 0,
  error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE setting (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE schema_version (version INTEGER NOT NULL);

-- Búsqueda de texto completo, sin acentos
CREATE VIRTUAL TABLE segment_fts USING fts5(
  text, content='segment', content_rowid='id', tokenize='unicode61 remove_diacritics 2'
);
CREATE VIRTUAL TABLE note_fts USING fts5(
  text, content='note', content_rowid='id', tokenize='unicode61 remove_diacritics 2'
);
-- Triggers de sincronización insert/update/delete para ambas tablas FTS (en la migración).
```

### 6.3 Archivos en disco
| Qué | Dónde (Windows) |
|---|---|
| Base de datos | `%LOCALAPPDATA%\VoxNote\voxnote.db` |
| Audio de reproducción y picos | `%LOCALAPPDATA%\VoxNote\media\{lessonId}\` |
| WAV temporal de 16 kHz | `%LOCALAPPDATA%\VoxNote\tmp\` (se borra al terminar) |
| Modelos | `%LOCALAPPDATA%\VoxNote\models\{asr|llm}\{modelId}\` |
| Caché de compilación de la NPU | `%LOCALAPPDATA%\VoxNote\cache\npu\` |
| Logs | `%LOCALAPPDATA%\VoxNote\logs\` |

En Linux se usa `~/.local/share/voxnote/` siguiendo XDG. La carpeta se puede cambiar en Configuración.

---

## 7. Protocolo entre Java y los motores

### 7.1 Reglas
- Transporte: **stdin/stdout** del proceso hijo, **un objeto JSON por línea** (UTF-8). **stderr** queda solo para logs.
- Cada comando lleva `id` (UUID), y las respuestas y eventos repiten ese `id`.
- Campo `v` con la versión del protocolo (`1`). Si el motor no la soporta, responde `error` con `code: "PROTOCOL_VERSION"`.
- Los esquemas viven en `contracts/ipc/*.schema.json` y son la **fuente de verdad**. Java y C++ los prueban en CI.
- El audio **no viaja por el canal**: se pasa la ruta del WAV. En vivo, los fragmentos se escriben en archivos temporales del ramdisk lógico de `tmp/`.

### 7.2 Comandos (Java → motor)
| `cmd` | Motor | Campos | Respuesta |
|---|---|---|---|
| `hello` | ambos | `v` | `ready` con versión, backends y dispositivos |
| `probe` | ambos | — | `devices`: lista con `type` (CPU/VULKAN/NPU), nombre, memoria |
| `load_model` | ambos | `model_path`, `device`, `options` (hilos, `npu_cache_dir`) | `model_loaded` o `error` |
| `transcribe` | asr | `wav_path`, `language` o null, `vad: true`, `beam_size` | eventos `progress`, `segment` y al final `done` |
| `live_chunk` | asr | `wav_path`, `offset_ms`, `final` | `segment` (parcial o final) |
| `generate` | llm | `prompt`, `json_schema`, `max_tokens`, `temperature` | `token` opcional, `done` con `json` |
| `cancel` | ambos | `target_id` | `canceled` |
| `unload` | ambos | — | `unloaded` |
| `shutdown` | ambos | — | el proceso termina con código 0 |

### 7.3 Ejemplo de transcripción
```json
{"v":1,"id":"a1","cmd":"load_model","model_path":"…/asr/whisper-small-q5_1.bin","device":"VULKAN","options":{"threads":6}}
{"v":1,"id":"a1","event":"model_loaded","device":"VULKAN","device_name":"Intel(R) Arc(TM) 130T GPU","ms":812}
{"v":1,"id":"t7","cmd":"transcribe","wav_path":"…/tmp/12.wav","language":"es","vad":true,"beam_size":5}
{"v":1,"id":"t7","event":"progress","ratio":0.24}
{"v":1,"id":"t7","event":"segment","idx":31,"start_ms":750000,"end_ms":758400,"text":"La primera forma normal pide…"}
{"v":1,"id":"t7","event":"done","segments":412,"detected_language":"es","rtf":0.08}
```

### 7.4 Errores
`{"event":"error","code":"…","message":"…","retryable":true|false}`. Códigos: `MODEL_NOT_FOUND`, `DEVICE_UNAVAILABLE`, `OUT_OF_MEMORY`, `BAD_AUDIO`, `CANCELED`, `PROTOCOL_VERSION`, `INTERNAL`.

### 7.5 Supervisión de procesos (`EngineSupervisor`)
- Arranca el motor bajo demanda y envía `hello`; espera `ready` máximo 10 s.
- Envía un ping de vida cada 15 s mientras hay trabajo.
- Si el proceso muere, marca el trabajo como `FAILED` con un mensaje claro, lo reinicia una vez y ofrece “Reintentar”.
- **Respaldo automático de dispositivo:** si `load_model` falla con `DEVICE_UNAVAILABLE` o `OUT_OF_MEMORY`, reintenta en el siguiente dispositivo (§8.3) y avisa con un toast.
- `voxnote-llm` se cierra 60 s después de su último trabajo para liberar la RAM.

---

## 8. Motores en C++

### 8.1 `voxnote-asr`
- **whisper.cpp** (submódulo con versión fijada) compilado con `GGML_VULKAN=ON`, más el backend CPU.
- **OpenVINO GenAI** `WhisperPipeline` para la NPU, con `STATIC_PIPELINE=true`. El modelo compilado se exporta como blob a `cache/npu/` la primera vez y se importa en las siguientes.
- **VAD** integrado de whisper.cpp (Silero) para saltar silencios.
- Normaliza los segmentos: une los menores de 1.5 s y corta los mayores de 30 s en límites de oración.
- Hilos: por defecto `min(6, núcleos_P + núcleos_E/2)`, configurable.

### 8.2 `voxnote-llm`
- **llama.cpp** (submódulo con versión fijada) con `GGML_VULKAN=ON` y CPU.
- **Salida obligatoria en JSON**: el esquema de `contracts/llm/*.schema.json` se convierte en gramática de llama.cpp para que el modelo no pueda responder fuera de formato.
- Contexto de 8192 tokens; resumen por partes (§9.3) para clases largas.

### 8.3 Política de dispositivos
| Situación | Orden de preferencia |
|---|---|
| Transcribir archivo, con corriente | VULKAN → CPU |
| Transcribir archivo, con batería | NPU → VULKAN → CPU |
| Grabación en vivo | NPU → VULKAN → CPU |
| LLM (resumen y repaso) | VULKAN → CPU |
| Usuario forzó un dispositivo en Configuración | Ese dispositivo; si falla, se avisa y se usa el respaldo |

### 8.4 Catálogo de modelos (v1)
| Nivel en la UI | ASR para gráfica o CPU | ASR para NPU | Tamaño aproximado |
|---|---|---|---|
| Rápida | whisper `base` (ggml q5_1) | whisper `base` OpenVINO int8 | ~60–150 MB |
| Balanceada (por defecto) | whisper `small` (ggml q5_1) | whisper `small` OpenVINO int8 | ~200–500 MB |
| Máxima | whisper `large-v3-turbo` (ggml q5_0) | whisper `large-v3-turbo` OpenVINO int4 | ~550 MB–1.6 GB |

| Uso | LLM | Requisito |
|---|---|---|
| Resumen y repaso | Modelo instruct de **3–4B parámetros**, GGUF **Q4_K_M**, con buen español | **Licencia Apache-2.0 o MIT**, verificada por el agente `oss-docs` antes de agregarlo al catálogo |

- El catálogo es un archivo `models.json` versionado, con `id`, URL, SHA-256, tamaño, licencia y dispositivo.
- Los pesos **nunca** se suben al repo.
- La descarga muestra tamaño y licencia y requiere confirmar.

### 8.5 Build
- `cmake --preset windows-vulkan-release` produce `voxnote-asr.exe` y `voxnote-llm.exe` más sus DLL.
- El runtime de OpenVINO se incluye como componente **opcional** del instalador (“Aceleración con NPU Intel”) porque agrega varios cientos de MB.

---

## 9. Flujos de la aplicación

### 9.1 Primer arranque
1. Bienvenida: “Todo se procesa en tu computadora”.
2. `HardwareService.probe()` muestra lo detectado (por ejemplo: CPU Ultra 5 225H ✓ · Gráfica Arc 130T ✓ · NPU AI Boost ✓).
3. Elegir modelos: recomienda **Balanceada + LLM de resumen** (unos 2.5 GB) con tamaño y licencia, o “Instalar desde archivo” para quien no tenga internet.
4. Descarga con progreso, pausa, reanudación y verificación SHA-256.
5. Prueba rápida con un audio de 10 s incluido para medir la velocidad real y guardarla.
6. Crear la primera materia.

### 9.2 Importar y transcribir un archivo
```mermaid
sequenceDiagram
  actor U as Estudiante
  participant H as HomeController
  participant I as ImportService
  participant Q as JobQueue
  participant F as FfmpegService
  participant E as EngineClient (ASR)
  participant DB as SQLite
  participant L as StudyAiService

  U->>H: arrastra clase10.m4a (Cálculo, Español, Balanceada)
  H->>I: importFiles(...)
  I->>DB: lesson(status=QUEUED) + job PREPARE_AUDIO
  I->>Q: enqueue
  Q->>F: wav 16 kHz mono + m4a de reproducción + picos
  F-->>DB: duration_ms, audio_path, peaks_path
  Q->>E: load_model + transcribe(wav)
  loop por cada segmento
    E-->>Q: segment
    Q-->>DB: insert segment (+FTS)
    Q-->>H: progreso y texto en vivo (AppState)
  end
  E-->>Q: done
  Q->>L: job SUMMARIZE + QUIZ
  L-->>DB: summary + quiz_item
  DB-->>H: lesson READY → toast "Clase lista para repasar"
```

Detalles:
- Varios archivos se transcriben **uno por uno** en el orden de la cola.
- **Cancelar** detiene el motor y conserva los segmentos ya obtenidos (estado `CANCELED`, con opción “Continuar”).
- Si la app se cierra a medio trabajo, al reabrir el trabajo vuelve a la cola desde el inicio. Los segmentos parciales se descartan para no duplicar.

### 9.3 Resumen y repaso (IA)
1. La transcripción se divide en bloques de unos 10 minutos.
2. **Fase de extracción:** por bloque, el LLM devuelve JSON con puntos (texto + `at_ms`), términos y tareas mencionadas.
3. **Fase de unión:** se combinan los bloques en un resumen final de 4–8 puntos, sin duplicados, y 3–10 preguntas con respuesta y `at_ms`.
4. Se valida contra el esquema. Si falla, se reintenta una vez con temperatura 0; si vuelve a fallar, la pestaña muestra “No se pudo generar el resumen” con botón Reintentar.
5. Los prompts están en `resources/prompts/` con versión (`summary.v1.txt`), y la versión se guarda junto con el resultado.
6. Cada `at_ms` que devuelva el LLM se **ajusta al segmento real más cercano**, para que ningún enlace apunte a un minuto inventado.

### 9.4 Grabación en vivo
1. Clic en el micrófono (o atajo `Ctrl+R`) → `MicCapture` a 16 kHz mono.
2. El VAD de Java (energía + duración mínima) corta frases de 2 a 15 s. Cada frase va a un WAV temporal y se envía con `live_chunk`.
3. El texto aparece en la tarjeta de grabación y en una vista de clase “en vivo”.
4. `Espacio` (o el botón) crea un marcador en el minuto actual.
5. Detener → se guarda el audio completo como clase, se re-transcribe opcionalmente con el modelo “Máxima” en la gráfica para pulir el texto, y se encola el resumen.

### 9.5 Estudiar una clase (pantalla Clase transcrita)
- El párrafo activo se calcula con el último segmento cuyo `start_ms` ≤ posición actual, revisando cada 200 ms mientras se reproduce.
- Clic en un párrafo, punto clave, nota o respuesta de repaso → `seek(at_ms)`.
- La posición se guarda en `last_position_ms` cada 5 s y al salir (de ahí sale “Ibas en 12:30”).
- El buscador filtra los segmentos con FTS5, sin acentos, y muestra el conteo de resultados.
- Doble clic en un párrafo permite corregir el texto (`edited = 1`).

### 9.6 Exportar
| Formato | Contenido |
|---|---|
| PDF de apuntes | Portada (materia, clase, fecha), resumen, términos, notas, marcadores y transcripción con minutos |
| DOCX | Transcripción completa con encabezados de minuto, editable |
| TXT | Solo el texto |
| SRT | Subtítulos con los tiempos de cada segmento |

### 9.7 Búsqueda global
Busca en `segment_fts` y `note_fts`, agrupa por clase y muestra fragmentos con la coincidencia resaltada. Clic → abre la clase en ese minuto.

### 9.8 Atajos de teclado
| Atajo | Acción |
|---|---|
| `Espacio` | Reproducir / pausar (en vivo: marcar momento) |
| `←` / `→` | -10 s / +10 s |
| `M` | Marcar el párrafo activo |
| `E` | Marcar como “Viene en el examen” |
| `N` | Nueva nota en el minuto actual |
| `Ctrl+F` | Buscar en la clase |
| `Ctrl+Shift+F` | Búsqueda global |
| `Ctrl+O` | Importar archivos |
| `Ctrl+R` | Grabar en vivo |
| `[` / `]` | Bajar / subir velocidad |

---

## 10. Diseño visual

La referencia aprobada es el lienzo **“VoxNote — interfaz”**, con sus tres pantallas: *Logo y paleta*, *Inicio y nueva grabación* y *Clase transcrita*. Las capturas se exportan a `docs/design/` y cualquier cambio visual se compara contra ellas.

### 10.1 Identidad
- **Nombre:** VoxNote (“Vox” en chocolate, “Note” en canela).
- **Lema:** *Escucha la clase. Quédate con lo importante.*
- **Logo:** cabeza del gato atigrado de Issi:
  - pelaje jengibre, rayas en la frente y las mejillas;
  - hocico crema de dos lóbulos, nariz rosa y boca;
  - ojos almendrados verde salvia con el ceño fruncido característico;
  - los bigotes son **ondas de sonido** a ambos lados.
- **Variantes del logo:** a color sobre chocolate (ícono de la app), a color sobre marfil y monocromo marfil sobre canela.
- Archivos: `docs/design/logo/voxnote-logo.svg`, `-mono.svg` e íconos `.ico` y `.png` (16, 32, 48, 256 px) generados desde el SVG.

### 10.2 Paleta (inspirada en el gato) y tokens
**Regla: no se usa blanco puro.** Toda superficie clara es crema o marfil.

| Token CSS | Nombre | Hex | Uso |
|---|---|---|---|
| `-vx-ginger` | Jengibre | `#E8A774` | Logo, ilustraciones |
| `-vx-tabby` | Atigrado | `#C9773F` | Parte reproducida de la onda, marcador activo |
| `-vx-cinnamon` | Canela | `#A9541F` | Botón principal, enlaces, foco |
| `-vx-cinnamon-dark` | Canela oscuro | `#8A4317` | Hover del principal, texto sobre durazno |
| `-vx-ginger-light` | Jengibre claro | `#F0B07E` | Acentos sobre chocolate (botón “Nueva transcripción”, progreso) |
| `-vx-chocolate` | Chocolate | `#43281A` | Barra lateral, botones oscuros, toasts |
| `-vx-chocolate-2` | Chocolate medio | `#5C3B28` | Elemento activo en la barra lateral |
| `-vx-ink` | Tinta | `#2E1F16` | Texto principal |
| `-vx-ink-2` | Tinta media | `#4A372B` | Texto de párrafos |
| `-vx-muted` | Café suave | `#6E5848` | Texto secundario |
| `-vx-cream` | Crema | `#F8EEE2` | Fondo de la app |
| `-vx-ivory` | Marfil | `#FFFAF3` | Tarjetas, paneles, campos |
| `-vx-peach` | Durazno | `#FCE3C8` | Párrafo activo, chips de términos |
| `-vx-sand` | Arena | `#E9D5C0` | Bordes y divisiones |
| `-vx-sage` | Ojo de gato | `#B5C4A1` | Íconos “local” sobre oscuro |
| `-vx-sage-dark` | Salvia oscuro | `#4F6A43` | Marcas de tiempo |
| `-vx-nose` | Nariz | `#D99A93` | Detalles del logo |
| `-vx-rec` | Grabar | `#E5675B` | Botón de grabación |
| `-vx-exam-bg` / `-vx-exam-fg` | Examen | `#FEF3C7` / `#92400E` | Etiqueta “Viene en el examen” y aviso de examen |

**Colores de materias** (elegibles al crear una): `#F59E0B`, `#B5C4A1`, `#A78BFA`, `#F472B6`, `#60A5FA`, `#F87171`, `#34D399`, `#FBBF24`.

`tokens.css` (JavaFX usa *looked-up colors* en `.root`):
```css
.root {
  -vx-cinnamon: #A9541F;  -vx-chocolate: #43281A;  -vx-cream: #F8EEE2;
  -vx-ivory: #FFFAF3;     -vx-peach: #FCE3C8;      -vx-sand: #E9D5C0;
  -vx-ink: #2E1F16;       -vx-muted: #6E5848;      -vx-sage-dark: #4F6A43;
  /* … resto de tokens … */
  -fx-font-family: "Plus Jakarta Sans";
  -fx-background-color: -vx-cream;
}
.button.primary { -fx-background-color: -vx-cinnamon; -fx-text-fill: -vx-ivory;
                  -fx-background-radius: 10; -fx-font-weight: bold; }
```

### 10.3 Tipografía
| Uso | Fuente | Tamaño / peso |
|---|---|---|
| Título de pantalla | Plus Jakarta Sans | 26–28 px, ExtraBold (800) |
| Título de sección | Plus Jakarta Sans | 15–17 px, Bold |
| Texto de transcripción | Plus Jakarta Sans | 15 px, Regular, interlineado 1.6 |
| Texto de interfaz | Plus Jakarta Sans | 13–14 px, Medium/SemiBold |
| Etiquetas en mayúsculas | Plus Jakarta Sans | 11–12 px, Bold, espaciado 0.06–0.08 em |
| Tiempos y códigos | JetBrains Mono | 11–13 px, Medium/Bold |

Ambas fuentes (licencia OFL) se **empaquetan** en la app y se cargan con `Font.loadFont`, sin depender de internet.

### 10.4 Medidas
- Espaciado en múltiplos de 4: 4, 8, 12, 16, 20, 24, 28, 32.
- Radios: 6 (chips pequeños), 8 (campos y botones secundarios), 10 (botones), 12–14 (tarjetas y paneles), 16 (zonas grandes), 999 (píldoras).
- Barra lateral de 240 px (se colapsa según el breakpoint, §10.8). Ventana mínima de 720×560; de referencia, 1280×800. Debe verse bien desde media pantalla hasta pantalla completa en monitores de 1920 px o más.
- Zonas clicables de al menos 36 px (44 px en los botones principales).

### 10.5 Pantallas

**Inicio** (diseñada)
- Saludo, subtítulo de privacidad y buscador global arriba a la derecha.
- Zona para arrastrar archivos con el contador de la cola, junto a la tarjeta oscura de **Grabar clase en vivo**. Al grabar muestra contador, texto en vivo y botón de detener con pulso; el pulso se desactiva si Windows tiene reducida la animación.
- Barra de opciones: materia, idioma y Precisión (Rápida / Balanceada / Máxima) con la explicación del modelo, su tamaño y el tiempo estimado.
- Aviso de examen con “Repasar ahora”.
- “Sigue donde te quedaste”: tres tarjetas con el progreso de escucha o de transcripción.

**Clase transcrita** (diseñada)
- Ruta de navegación, título, datos de la clase, menú Exportar y botón principal “Repasar clase”.
- Reproductor: reproducir/pausar, -10 s, tiempo, onda con la parte reproducida en atigrado (clic o arrastre para saltar), duración y velocidad.
- Columna de transcripción: buscador con conteo, párrafos con minuto en salvia, el activo resaltado en durazno, etiqueta “Viene en el examen” y botón de marcador por párrafo. Al pie, los atajos.
- Panel con pestañas: **Resumen** (puntos con minuto, términos, invitación al repaso), **Mis notas (n)** (lista y campo para nueva nota en el minuto actual) y **Repaso** (progreso, tarjeta, “Mostrar respuesta”, “La sabía” / “Repasar otra vez”, resultado final).
- Toasts abajo al centro para confirmar acciones.

**Pantallas por diseñar** (con los mismos tokens y componentes antes de la Fase 6)
| Pantalla | Contenido |
|---|---|
| Primer arranque | 4 pasos (§9.1) con ilustración del gato |
| Materia | Lista de clases de una materia, filtros, botón importar |
| Marcadores | Todos los marcadores agrupados por materia y clase; filtro “Solo examen” |
| Búsqueda global | Resultados agrupados con fragmento resaltado |
| Configuración | Modelos (instalar, borrar, espacio), dispositivo, carpeta de datos, idioma, atajos, “Acerca de” y licencias |
| Estados vacíos y de error | Sin materias, sin clases, motor no disponible, sin espacio en disco, modelo faltante |

### 10.6 Componentes propios
| Componente | Descripción |
|---|---|
| `WaveformView` | `Canvas` que pinta los picos precalculados; colores reproducido/pendiente; teclado accesible (←/→) |
| `TranscriptListView` | `ListView` virtualizado de `TranscriptCell`, para miles de segmentos sin lag |
| `TranscriptCell` | Minuto + etiqueta + texto + botón de marcador; estilos activo, coincidencia y hover |
| `SubjectDot` / `TagChip` | Punto de color de materia y etiquetas |
| `ReviewCard` | Pregunta, respuesta revelable y botones |
| `Toast` | Mensaje temporal (2.4 s) con ícono de confirmación |
| `JobProgressCard` | Tarjeta de la barra lateral con el trabajo en curso |

### 10.7 Accesibilidad
- Contraste mínimo 4.5:1 en texto (los colores de §10.2 ya lo cumplen en sus combinaciones previstas).
- Todo se puede usar con teclado, con foco visible en canela.
- `accessibleText` en botones de solo ícono.
- Respeta el escalado de pantalla de Windows (125–150%).
- Desactiva las animaciones decorativas si Windows tiene la animación reducida.

### 10.8 Bootstrap y diseño responsivo (obligatorio)

**Regla:** toda pantalla se arma con la **cuadrícula Bootstrap** (`BsContainer` → `BsRow` → `BsCol`) y los componentes usan **clases de BootstrapFX**. No se permiten anchos fijos en píxeles para columnas de contenido; solo la barra lateral y los íconos tienen tamaño fijo.

#### Por qué dos piezas
- **BootstrapFX** es un port parcial de Bootstrap para JavaFX: una hoja de estilos con clases como `btn`, `btn-primary`, `alert`, `panel`, `badge`, `lbl`, `progress-bar` y `text-*`, ajustada al CSS propio de JavaFX. **No trae cuadrícula**, y su último cambio en GitHub fue en 2021.
- Por eso VoxNote incluye su propia **cuadrícula de 12 columnas con los breakpoints de Bootstrap 5**, en `view/layout`. La construye el agente `ui-javafx` en la Fase 0.

#### Breakpoints (iguales a Bootstrap 5, medidos por el ancho de la ventana)
| Breakpoint | Ancho de la ventana | Clase en `.root` |
|---|---|---|
| `xs` | < 576 px | `bp-xs` |
| `sm` | ≥ 576 px | `bp-sm` |
| `md` | ≥ 768 px | `bp-md` |
| `lg` | ≥ 992 px | `bp-lg` |
| `xl` | ≥ 1200 px | `bp-xl` |
| `xxl` | ≥ 1400 px | `bp-xxl` |

#### API de la cuadrícula (`dev.voxnote.view.layout`)
| Clase | Qué hace |
|---|---|
| `Breakpoint` | Enum con los umbrales de la tabla |
| `Responsive` | Escucha el ancho de la `Scene`, publica `currentBreakpoint` (propiedad observable) y pone la clase `bp-*` en `.root` |
| `BsContainer` | Contenedor con `max-width` por breakpoint (como `.container`) o fluido (`fluid="true"`) y padding lateral |
| `BsRow` | Fila de 12 columnas con `gutter` (por defecto 24 px). Reacomoda las columnas al cambiar de breakpoint y las pasa a la siguiente línea cuando suman más de 12 |
| `BsCol` | Columna con `span` por breakpoint (`xs`, `sm`, `md`, `lg`, `xl`, `xxl`; heredan hacia arriba como en Bootstrap), `offset`, `order` y visibilidad (`hideBelow="md"`, `hideAbove="lg"`) |
| `BsVisibility` | Utilidad para ocultar **y sacar del layout** (`setVisible` + `setManaged`) cualquier nodo según el breakpoint, equivalente a `d-none d-lg-block` |

Uso en FXML:
```xml
<BsContainer fluid="true">
  <BsRow gutter="20">
    <BsCol xs="12" lg="8">   <!-- transcripción -->
      <fx:include source="transcript.fxml"/>
    </BsCol>
    <BsCol xs="12" lg="4">   <!-- panel de estudio -->
      <fx:include source="study-panel.fxml"/>
    </BsCol>
  </BsRow>
</BsContainer>
```

#### Comportamiento por pantalla
| Elemento | `xs`–`sm` (< 768) | `md` (768–991) | `lg` o más (≥ 992) |
|---|---|---|---|
| Barra lateral | Oculta; botón de menú (☰) en la barra superior que la abre encima del contenido | Colapsada a 72 px, solo íconos con tooltip | Completa, 240 px |
| Inicio: zona de importar + grabar | Una debajo de otra (`xs=12`) | Una debajo de otra (`md=12`) | Lado a lado (`lg=8` / `lg=4`) |
| Inicio: barra de opciones | Cada campo en su propia fila | Dos por fila | Todo en una fila |
| Inicio: tarjetas “Sigue donde te quedaste” | 1 por fila (`xs=12`) | 2 por fila (`md=6`) | 3 por fila (`lg=4`); 4 en `xxl` (`xxl=3`) |
| Clase: transcripción + panel de estudio | El panel pasa a una pestaña: “Transcripción · Resumen · Notas · Repaso” | Panel abajo de la transcripción, plegable | Lado a lado (`lg=8` / `lg=4`; en `xxl`, `9` / `3`) |
| Clase: reproductor | Onda con menos barras; velocidad y -10 s en un menú | Completo | Completo |
| Clase: atajos al pie | Ocultos | Ocultos | Visibles |
| Configuración | Secciones apiladas | Menú de secciones arriba | Menú de secciones a la izquierda (`lg=3`) y contenido (`lg=9`) |

#### Tema del gato sobre Bootstrap
`bootstrap-theme.css` se carga **después** de `bootstrapfx.css` y reemplaza sus colores azules por la paleta del gato:

| Clase BootstrapFX | En VoxNote |
|---|---|
| `btn-primary` | Fondo `-vx-cinnamon`, texto `-vx-ivory`, radio 10 |
| `btn-default` | Fondo `-vx-ivory`, borde `-vx-sand`, texto `-vx-ink` |
| `btn-success` | Se usa como botón oscuro: fondo `-vx-chocolate` |
| `btn-danger` | Fondo `-vx-rec` (grabar, borrar) |
| `alert-warning` | Aviso de examen (`-vx-exam-bg` / `-vx-exam-fg`) |
| `alert-info` | Avisos generales en `-vx-peach` |
| `panel`, `panel-default` | Tarjetas `-vx-ivory` con borde `-vx-sand` y radio 14 |
| `badge`, `lbl-*` | Etiquetas de materia y chips de términos |
| `progress-bar` | Barra `-vx-cinnamon` sobre `-vx-sand` |
| `text-muted` | `-vx-muted` |

Todo blanco que BootstrapFX ponga por defecto se sustituye por `-vx-ivory` (§10.2: sin blanco puro).

#### Cómo se prueba
- Pruebas TestFX que abren cada pantalla en **seis anchos**: 560, 700, 900, 1100, 1300 y 1600 px. Comprueban que no haya nodos encimados ni cortados, que las columnas tengan el `span` esperado y que la barra lateral esté en el modo correcto.
- El agente `revisor-ux` genera capturas en esos seis anchos en cada PR que cambie la interfaz (`build/screens/{pantalla}-{ancho}.png`).

---

## 11. Rendimiento y uso de recursos

### 11.1 Presupuesto de RAM (16 GB compartidos con la gráfica)
| Componente | RAM aproximada |
|---|---|
| Windows y otras apps | ~4–5 GB |
| VoxNote interfaz (JVM con `-Xmx512m`) | ~250–400 MB |
| `voxnote-asr` con `small` | ~0.6–1 GB |
| `voxnote-asr` con `large-v3-turbo` | ~1.5–2.5 GB |
| `voxnote-llm` 3–4B Q4 con contexto de 8k | ~2.5–3.5 GB |

### 11.2 Reglas de planificación (`JobQueue`)
1. **Un trabajo pesado de gráfica a la vez:** nunca Whisper y el LLM al mismo tiempo.
2. La grabación en vivo tiene prioridad. Si usa la NPU, la cola de la gráfica puede seguir; si usa la gráfica, la cola se pausa.
3. El LLM empieza solo cuando el ASR terminó y liberó su modelo (`unload`).
4. Los motores corren con prioridad de proceso *por debajo de lo normal* para que la interfaz siempre responda.

### 11.3 Metas de rendimiento (se validan con `tools/bench` en la Fase 3)
| Métrica | Meta en el equipo de referencia |
|---|---|
| Arranque de la app hasta Inicio usable | < 2 s |
| RAM de la interfaz en reposo | < 400 MB |
| Transcribir 1 h, Balanceada, gráfica | ≤ 10 min (RTF ≤ 0.17) |
| Transcribir 1 h, Máxima, gráfica | ≤ 20 min |
| Retraso del texto en vivo (NPU) | ≤ 3 s después de cada frase |
| Resumen + repaso de 1 h de clase | ≤ 2 min |
| Precisión (WER) en español con fixtures de clase, Balanceada | ≤ 15% |
| Lista de 2,000 segmentos | Desplazamiento a 60 fps |

Si una meta no se cumple, el agente `qa` abre un issue con la medición y el agente responsable propone un ajuste: modelo, cuantización, hilos o dispositivo.

---

## 12. Equipo multiagente

### 12.1 Cómo trabaja el equipo
- **Issi** es el dueño del producto: aprueba el alcance de cada fase, revisa y aprueba cada Pull Request y decide cuando hay dudas.
- El **agente líder** es la sesión principal de Claude Code. Lee este roadmap y `CLAUDE.md`, parte cada fase en tareas (issues de GitHub), las asigna a los subagentes, integra resultados y prepara el PR.
- Los **subagentes** están definidos en `.claude/agents/*.md`, con su especialidad, las carpetas que puede tocar y las herramientas permitidas.
- Cada subagente trabaja en su propio **git worktree y rama** (`feat/<fase>-<tarea>`) para no pisarse.

```mermaid
flowchart TB
  ISSI["Issi<br/>dueño del producto"] -->|aprueba fase y PRs| LEAD
  LEAD["Agente líder<br/>(sesión principal)"] --> ARQ[arquitecto]
  LEAD --> UI[ui-javafx]
  LEAD --> MOD[modelo-datos]
  LEAD --> INT[integracion]
  LEAD --> ASR[motor-asr]
  LEAD --> LLM[motor-llm]
  LEAD --> QA[qa]
  LEAD --> UX[revisor-ux]
  LEAD --> REL[release-devops]
  LEAD --> DOC[oss-docs]
  ARQ -. contratos .-> UI & MOD & INT & ASR & LLM
  QA -. bloquea si falla .-> LEAD
  UX -. bloquea si difiere del diseño .-> LEAD
```

### 12.2 Roles
| Agente | Responsabilidad | Carpetas que puede editar | Entrega |
|---|---|---|---|
| `arquitecto` | Contratos (`contracts/`), esquema de BD, ADRs, revisar los límites de MVC | `contracts/`, `docs/adr/`, `app/src/main/resources/dev/voxnote/db/migrations/` | Contratos versionados + ADR aprobado |
| `ui-javafx` | Views (FXML, CSS, controles), Controllers, cuadrícula Bootstrap y tema sobre BootstrapFX | `app/.../view/` (incluye `view/layout/`), `app/.../controller/`, `resources/.../fxml/`, `css/`, `fonts/`, `icons/` | Pantallas fieles al diseño, enlazadas al estado |
| `modelo-datos` | Dominio, repositorios SQLite, servicios, estado observable, cola de trabajos, exportadores | `app/.../model/` (excepto `engine/` y `media/`) | Servicios con pruebas unitarias |
| `integracion` | `EngineClient`, `EngineSupervisor`, FFmpeg, micrófono, picos de onda | `app/.../model/engine/`, `app/.../model/media/` | Integración probada contra motores simulados |
| `motor-asr` | `voxnote-asr`: whisper.cpp, Vulkan, OpenVINO NPU, VAD | `engines/asr/`, `engines/common/` | Binario + pruebas Catch2 + benchmark |
| `motor-llm` | `voxnote-llm`: llama.cpp, gramática JSON, prompts | `engines/llm/`, `app/.../resources/.../prompts/`, `contracts/llm/` (propone; el arquitecto aprueba) | Binario + prompts versionados + evaluación |
| `qa` | Pruebas de integración, TestFX, ArchUnit, WER, benchmarks; puerta de calidad | `app/src/test/`, `engines/**/tests/`, `tools/bench/`, `tools/fixtures/` | Informe de pruebas por PR |
| `revisor-ux` | Compara las pantallas con el diseño y revisa accesibilidad y textos en español | solo lectura + `docs/design/` | Lista de diferencias o aprobación |
| `release-devops` | Gradle, CMake, CI, jlink/jpackage, instalador, firma y versiones | `build.gradle.kts`, `settings.gradle.kts`, `engines/CMakeLists.txt`, `.github/`, `packaging/` | Pipelines verdes + MSI |
| `oss-docs` | README, CONTRIBUTING, manual, avisos de terceros y licencias de modelos | `README.md`, `CONTRIBUTING.md`, `docs/user/`, `THIRD_PARTY_NOTICES.md`, `models.json` (licencias) | Documentación al día |

**Regla de propiedad:** un agente **no edita** carpetas ajenas. Si necesita un cambio fuera de las suyas, lo pide al agente líder, que lo asigna al dueño.

### 12.3 Ejemplo de definición de subagente
`.claude/agents/ui-javafx.md`
```markdown
---
name: ui-javafx
description: Construye y modifica Views (FXML, CSS, controles JavaFX) y Controllers de VoxNote. Úsalo para cualquier pantalla, componente visual, estilo o manejo de eventos de la interfaz.
tools: Read, Edit, Write, Glob, Grep, Bash
model: sonnet
---
Eres el desarrollador de interfaz de VoxNote (JavaFX 25, MVC).

Reglas:
- Solo editas: app/src/main/java/dev/voxnote/view/**, app/src/main/java/dev/voxnote/controller/**,
  app/src/main/resources/dev/voxnote/{fxml,css,fonts,icons}/**.
- Las Views solo se enlazan a propiedades de model/state. Nunca llamas repositorios ni procesos.
- Los Controllers llaman servicios de model/service y nada más.
- Usa los tokens de css/tokens.css (ver ROADMAP §10). Prohibido el blanco puro (#FFFFFF).
- Bootstrap es obligatorio (ROADMAP §10.8): arma cada pantalla con BsContainer/BsRow/BsCol
  y estiliza con clases de BootstrapFX (btn, btn-primary, panel, alert, badge…) más bootstrap-theme.css.
  Nada de anchos fijos en columnas de contenido. Verifica los 6 anchos de prueba.
- Todo texto visible en español de México, con tildes correctas.
- Antes de terminar: ./gradlew :app:check (incluye ArchUnit y TestFX) debe pasar.
- Reporta: archivos cambiados, capturas generadas en build/screens/, pendientes.
```
Los demás agentes siguen la misma plantilla. El agente `qa` y el `revisor-ux` usan `model: opus` porque sus revisiones bloquean el PR; los demás usan `sonnet`.

### 12.4 `CLAUDE.md` (reglas globales)
- Leer `ROADMAP.md` y el ADR relacionado antes de empezar una tarea.
- **Contratos primero:** ningún agente implementa un mensaje IPC ni una tabla que no exista en `contracts/` o en las migraciones.
- Commits con *Conventional Commits* (`feat(ui): …`, `fix(asr): …`). PR pequeños, de menos de 400 líneas cuando sea posible.
- Formato: Spotless (Java, Google Java Format) y clang-format (C++). Un hook de Claude Code lo aplica después de cada edición.
- Nada de red en tiempo de ejecución, salvo en `ModelManager`.
- Prohibido subir pesos de modelos, audios privados o secretos.
- Idioma: código y comentarios en inglés; textos de la interfaz y documentación de usuario en español.

### 12.5 Ciclo de una tarea
1. El agente líder crea el issue con contexto, criterios de aceptación y agente asignado.
2. Si toca contratos, el `arquitecto` los actualiza primero y el agente líder los aprueba.
3. El agente asignado implementa en su worktree y escribe las pruebas unitarias.
4. `qa` corre la batería completa y deja su informe. `revisor-ux` revisa si hay cambios visuales.
5. El agente líder abre el PR con resumen, capturas e informe de QA.
6. **Issi revisa y aprueba.** Squash merge a `main`.
7. `oss-docs` actualiza el CHANGELOG y, si aplica, el manual.

---

## 13. Fases del roadmap

Duraciones estimadas en semanas de trabajo, con Issi revisando a medio tiempo. Se ajustan al cerrar cada fase.

### Fase 0 — Fundaciones (1 semana)
| Tarea | Agente |
|---|---|
| Crear el repo `voxnote` en GitHub, licencia MIT, plantillas de issues y PR, protección de `main` | release-devops |
| Esqueleto Gradle + JavaFX + módulo JPMS; esqueleto CMake con submódulos fijados | release-devops |
| CI: build y pruebas Java + build C++ (CPU) en `windows-latest` | release-devops |
| `CLAUDE.md`, `.claude/agents/*`, ADR-001 a ADR-010 (§17) | arquitecto |
| Contratos v1: `contracts/ipc/*.schema.json`, `contracts/llm/*.schema.json`, `V001__init.sql` | arquitecto |
| Exportar el diseño a `docs/design/` y crear `tokens.css` | ui-javafx + revisor-ux |
| Agregar BootstrapFX; construir `Breakpoint`, `Responsive`, `BsContainer`, `BsRow`, `BsCol`, `BsVisibility`; crear `bootstrap-theme.css` con la paleta del gato | ui-javafx |
| Pruebas de la cuadrícula: spans, offsets, saltos de línea y cambio de breakpoint en los 6 anchos | qa |
| README inicial (qué es, estado, cómo compilar) | oss-docs |

**Hecho cuando:** CI verde; la app abre una ventana con la barra lateral, la paleta y una fila de prueba de `BsRow`/`BsCol` que se reacomoda bien al redimensionar; y `voxnote-asr --version` responde.

### Fase 1 — Transcripción mínima de punta a punta (2 semanas)
| Tarea | Agente |
|---|---|
| `voxnote-asr` con `hello`, `probe`, `load_model`, `transcribe` en CPU, eventos `segment` y `done` | motor-asr |
| `EngineClient` + `EngineSupervisor` + motor simulado para pruebas | integracion |
| `FfmpegService`: WAV 16 kHz, m4a de reproducción, duración | integracion |
| Repositorios y servicios: Subject, Lesson, Segment, Job; `JobQueue` | modelo-datos |
| Inicio básico: elegir archivo, materia e idioma; progreso; lista de segmentos en vivo | ui-javafx |
| Fixtures de audio en español (licencia libre) con transcripción de referencia y cálculo de WER | qa |

**Hecho cuando:** importar un MP4 de 10 min muestra el texto en vivo, se guarda en SQLite, sobrevive a reiniciar la app y la cancelación funciona.

### Fase 2 — Clase transcrita y MVC completo (2 semanas)
| Tarea | Agente |
|---|---|
| Pantalla Clase transcrita: reproductor, `WaveformView`, `TranscriptListView`, párrafo activo, saltos, velocidad, -10 s | ui-javafx |
| `PlaybackService`, `WaveformBuilder` (picos) | integracion |
| Marcadores (incluido examen), notas, última posición, búsqueda en la clase (FTS5) | modelo-datos |
| Navegación, barra lateral con materias y contadores, toasts, atajos | ui-javafx |
| Reglas ArchUnit de MVC + pruebas TestFX de la pantalla | qa |
| Revisión contra el diseño | revisor-ux |

**Hecho cuando:** la pantalla coincide con el diseño en `lg`, se reacomoda según §10.8 en los 6 anchos de prueba, todo lo de §9.5 funciona y ArchUnit está en verde.

### Fase 3 — Aceleración y modelos (2 semanas)
| Tarea | Agente |
|---|---|
| Build con Vulkan; selección de dispositivo; respaldo automático | motor-asr |
| `ModelManager`: catálogo `models.json`, descarga con SHA-256, instalar desde archivo | modelo-datos + integracion |
| Niveles de precisión ligados al catálogo | ui-javafx |
| `tools/bench`: RTF y WER por modelo y dispositivo en el equipo de referencia | qa |
| Ajustar hilos, cuantización y VAD según los resultados | motor-asr |

**Hecho cuando:** se cumplen las metas de transcripción de §11.3 (o hay un ADR que justifique el ajuste).

### Fase 4 — IA de estudio: resumen y repaso (2 semanas)
| Tarea | Agente |
|---|---|
| `voxnote-llm` con Vulkan, gramática desde el JSON Schema, `generate` y `cancel` | motor-llm |
| Prompts `summary.v1` y `quiz.v1`, resumen por partes, ajuste de `at_ms` al segmento real | motor-llm |
| Elegir el LLM (3–4B, Q4_K_M, licencia Apache-2.0/MIT) y agregarlo al catálogo | motor-llm + oss-docs |
| `StudyAiService`, `ReviewService`, tablas summary y quiz_item | modelo-datos |
| Pestañas Resumen y Repaso, botón “Repasar clase”, aviso de examen en Inicio | ui-javafx |
| Evaluación: 10 clases de prueba revisadas a mano (puntos correctos, minutos correctos, preguntas útiles) | qa |

**Hecho cuando:** una clase de 1 h genera resumen y repaso en ≤ 2 min, 100% con JSON válido y minutos que llevan al lugar correcto.

### Fase 5 — Grabación en vivo con NPU (2 semanas)
| Tarea | Agente |
|---|---|
| Backend OpenVINO GenAI en `voxnote-asr` (NPU, `STATIC_PIPELINE`, caché de blob) | motor-asr |
| `MicCapture`, VAD en Java, `live_chunk` | integracion |
| `LiveSessionService`: marcar momentos, detener, re-transcripción opcional | modelo-datos |
| Tarjeta de grabación y vista de clase en vivo | ui-javafx |
| Medir el retraso del texto y el consumo de batería (NPU contra gráfica) | qa |

**Hecho cuando:** 30 min de grabación en vivo con retraso ≤ 3 s y la clase queda guardada y resumida.

### Fase 6 — Completar la v1 (2 semanas)
| Tarea | Agente |
|---|---|
| Diseñar y construir las pantallas faltantes (§10.5) | ui-javafx + revisor-ux |
| Exportadores: PDF, DOCX, TXT, SRT | modelo-datos |
| Búsqueda global y pantalla de marcadores | modelo-datos + ui-javafx |
| Primer arranque completo | ui-javafx + integracion |
| Estados vacíos, de error y textos finales | ui-javafx + revisor-ux |
| Pruebas de punta a punta de todos los flujos de §9 | qa |

### Fase 7 — Lanzamiento v1.0 para Windows (1 semana)
| Tarea | Agente |
|---|---|
| `jlink` + `jpackage` → MSI con ícono del gato, accesos directos y componente opcional “Aceleración NPU” | release-devops |
| `THIRD_PARTY_NOTICES.md` (whisper.cpp, llama.cpp, OpenVINO, FFmpeg, fuentes, modelos) | oss-docs |
| Manual de usuario, capturas, GIF de demostración y README final | oss-docs |
| Pruebas en una instalación limpia de Windows 11 | qa |
| Release `v1.0.0` en GitHub con el MSI y su SHA-256 | release-devops |

### Fase 8 — v1.1 para Linux (2 semanas)
- Builds de los motores en `ubuntu-24.04` (Vulkan + CPU; NPU si hay driver).
- Rutas XDG, `.deb` con `jpackage` y CI para Linux.
- Pruebas en el Ubuntu 24.04 de Issi.

**Total estimado para la v1.0:** unas 14 semanas. Con Linux: unas 16.

---

## 14. Calidad y pruebas

| Tipo | Herramienta | Qué cubre | Cuándo |
|---|---|---|---|
| Unitarias Java | JUnit 5 + AssertJ | Servicios, repositorios (SQLite en memoria), exportadores, VAD | Cada PR |
| Arquitectura | ArchUnit | `model` no depende de `view`/`controller`; `view` no depende de `repository`/`engine`; controladores sin JDBC | Cada PR |
| Interfaz | TestFX (modo headless con Monocle) | Navegación, marcadores, búsqueda, pestañas, atajos | Cada PR |
| Responsivo | TestFX en 560, 700, 900, 1100, 1300 y 1600 px | Spans de la cuadrícula, modo de la barra lateral, sin nodos encimados ni cortados | Cada PR con cambios de interfaz |
| Bootstrap obligatorio | ArchUnit + revisión de FXML | Cada pantalla usa `BsContainer`/`BsRow`/`BsCol`; no hay `prefWidth` fijo en columnas de contenido | Cada PR |
| Contratos | Validación de JSON Schema en Java y C++ | Cada mensaje IPC y salida del LLM | Cada PR |
| Integración | Motor simulado (lee respuestas grabadas) | `EngineClient`, supervisor, cancelación, caídas | Cada PR |
| Unitarias C++ | Catch2 | Normalización de segmentos, parser del protocolo, selección de dispositivo | Cada PR |
| Precisión | `tools/bench` con WER | Calidad por modelo | Semanal y antes de cada release |
| Rendimiento | `tools/bench` (RTF, RAM, latencia) | Metas de §11.3 | Antes de cada release, en el equipo de referencia |
| Manual | Checklist de release | Instalación limpia y flujos completos | Antes de cada release |

**Cobertura mínima:** 80% en `model/service` y `model/repository`.

El CI no tiene GPU ni NPU, así que corre los motores en CPU con el modelo `base`. Las pruebas de Vulkan y NPU se corren en el equipo de Issi con `tools/bench`, y los resultados se suben a `docs/bench/`.

---

## 15. Código abierto y licencias

| Componente | Licencia | Cómo se usa |
|---|---|---|
| Código de VoxNote | **MIT** | Repo público |
| whisper.cpp / llama.cpp | MIT | Submódulos, enlazados en los motores |
| OpenVINO / OpenVINO GenAI | Apache-2.0 | DLL incluidas en el componente opcional |
| FFmpeg | **LGPL** (compilación sin componentes GPL) | Binario aparte llamado por proceso; se incluye su aviso y cómo obtener el código |
| Modelos Whisper | MIT | Descargados, no incluidos en el repo |
| LLM | Apache-2.0 o MIT (requisito) | Descargado; licencia mostrada antes de descargar |
| Plus Jakarta Sans, JetBrains Mono | SIL OFL 1.1 | Empaquetadas |
| BootstrapFX | MIT | Dependencia de Maven (se copia a `vendor/` si hay que parcharla) |
| PDFBox, docx4j, Jackson, sqlite-jdbc, Logback | Apache-2.0 / EPL / LGPL según cada una | Dependencias de Maven; listadas en `THIRD_PARTY_NOTICES.md` |

**Repositorio:**
- `main` protegida, solo con PR aprobado por Issi.
- Versionado SemVer y CHANGELOG generado desde los commits.
- Issues etiquetados: `fase-N`, `agente:<nombre>`, `bug`, `diseño`, `good first issue`.
- `CONTRIBUTING.md` explica cómo contribuir, con IA o sin ella.
- Código de conducta: Contributor Covenant.

---

## 16. Riesgos y mitigaciones

| Riesgo | Impacto | Mitigación |
|---|---|---|
| La NPU de 13 TOPS es lenta para modelos grandes | Retraso alto en vivo | Usar `base`/`small` en la NPU; respaldo a la gráfica; medir en la Fase 5 |
| Drivers de Vulkan o de la NPU desactualizados | El motor no arranca en esa ruta | `probe` al iniciar, respaldo automático y aviso para actualizar drivers |
| Poca RAM con modelos grandes | Errores por falta de memoria | Un trabajo pesado a la vez, cerrar el LLM al terminar y recomendar el modelo según la RAM detectada |
| El LLM inventa datos o minutos | Apuntes incorrectos | Gramática JSON, ajuste de `at_ms` al segmento real, prompts que solo usan el texto dado y evaluación manual |
| Choque de `ggml` entre whisper.cpp y llama.cpp | No compila | Dos binarios separados (ADR-003) |
| Licencia del LLM incompatible | Problemas legales al distribuir | Solo Apache-2.0/MIT, revisado por `oss-docs` |
| El instalador pesa mucho con OpenVINO | Mala primera impresión | OpenVINO como componente opcional; modelos descargados aparte |
| Agentes que se pisan en el código | Conflictos y regresiones | Carpetas por agente, worktrees, contratos primero, QA y revisión de Issi |
| Audio de mala calidad (salón con eco) | Texto con errores | VAD, nivel Máxima, edición de párrafos y consejo de grabar cerca del profesor |
| Formatos raros de video | Falla la importación | FFmpeg y mensajes de error claros con el formato detectado |
| BootstrapFX sin mantenimiento desde 2021 | Algún estilo falla con JavaFX 25 | Fijar la versión 0.4.0; si algo se rompe, copiar su CSS (MIT) a `vendor/bootstrapfx/` y corregirlo ahí. La cuadrícula es código propio, así que no depende de ellos |
| Bootstrap web vs. JavaFX | Alguien intenta meter Bootstrap 5 en un `WebView` | ADR-013 lo prohíbe: duplicaría la RAM de la interfaz |

---

## 17. Registro de decisiones (ADR)

| ADR | Decisión | Estado |
|---|---|---|
| 001 | Interfaz en Java 25 + JavaFX 25 con patrón MVC | Aceptada |
| 002 | Motores de IA en C++ como procesos aparte, comunicados por JSON Lines (stdin/stdout) | Aceptada |
| 003 | Dos motores separados: `voxnote-asr` y `voxnote-llm` | Aceptada |
| 004 | whisper.cpp con Vulkan para archivos; OpenVINO GenAI para la NPU | Aceptada |
| 005 | llama.cpp con Vulkan y salida restringida por JSON Schema para el LLM | Aceptada |
| 006 | SQLite con FTS5 como única base de datos | Aceptada |
| 007 | FFmpeg como binario LGPL externo | Aceptada |
| 008 | Windows primero (v1.0), Ubuntu después (v1.1) | Aceptada |
| 009 | Código bajo MIT; modelos descargados, nunca incluidos | Aceptada |
| 010 | Desarrollo con subagentes de Claude Code, carpetas por agente e Issi como aprobador final | Aceptada |
| 011 | En la v1 se reproduce solo audio; video sincronizado al backlog | Aceptada |
| 012 | Sin blanco puro en la interfaz; paleta del gato como tokens CSS | Aceptada |
| 013 | Bootstrap obligatorio: BootstrapFX para componentes + cuadrícula propia de 12 columnas con breakpoints de Bootstrap 5; prohibido Bootstrap web en `WebView` | Aceptada |

Cada ADR tiene su archivo en `docs/adr/NNN-titulo.md` con contexto, decisión, alternativas y consecuencias. Cambiar una decisión requiere un ADR nuevo que la reemplace.

---

## 18. Glosario

| Término | Significado |
|---|---|
| **ASR** | Reconocimiento automático de voz: convertir audio en texto |
| **Whisper** | Familia de modelos de ASR de código abierto |
| **LLM** | Modelo de lenguaje; aquí genera resúmenes y preguntas |
| **NPU** | Procesador especializado en IA de bajo consumo (Intel AI Boost) |
| **Vulkan** | API gráfica y de cómputo que permite usar la gráfica integrada |
| **OpenVINO** | Kit de Intel para correr modelos en CPU, gráfica y NPU de Intel |
| **VAD** | Detección de actividad de voz: encuentra dónde hay habla y salta silencios |
| **RTF** | Factor de tiempo real: tiempo de proceso ÷ duración del audio (0.1 = 10 veces más rápido que tiempo real) |
| **WER** | Tasa de error de palabras: qué tan distinta es la transcripción de la referencia |
| **Cuantización (q5, Q4_K_M, int8, int4)** | Reducir la precisión de los números del modelo para que pese y consuma menos |
| **FTS5** | Motor de búsqueda de texto completo de SQLite |
| **JSON Lines** | Un objeto JSON por línea de texto |
| **Subagente** | Agente especializado de Claude Code con instrucciones, herramientas y carpetas propias |
| **ADR** | Registro de una decisión de arquitectura |
| **MVC** | Modelo-Vista-Controlador: separa datos y lógica, presentación y manejo de eventos |
| **BootstrapFX** | Port parcial de Bootstrap para JavaFX: clases CSS de botones, alertas, paneles, etiquetas, etc. |
| **Breakpoint** | Ancho de ventana a partir del cual cambia el acomodo de la pantalla (xs, sm, md, lg, xl, xxl) |
| **Cuadrícula de 12 columnas** | Sistema de Bootstrap: cada fila se divide en 12 partes y cada columna ocupa cierto número según el breakpoint |
