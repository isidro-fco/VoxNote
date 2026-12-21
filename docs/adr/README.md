# Registro de decisiones de arquitectura (ADR)

Cada ADR documenta contexto, decisión, alternativas y consecuencias. Cambiar una decisión requiere un ADR nuevo que la reemplace.

| ADR | Decisión | Estado |
|---|---|---|
| [001](001-interfaz-java-javafx-mvc.md) | Interfaz en Java 25 + JavaFX 25 con patrón MVC | Aceptada |
| [002](002-motores-como-procesos-json-lines.md) | Motores de IA en C++ como procesos aparte, comunicados por JSON Lines | Aceptada |
| [003](003-dos-motores-separados.md) | Dos motores separados: voxnote-asr y voxnote-llm | Aceptada |
| [004](004-whisper-vulkan-y-openvino-npu.md) | whisper.cpp con Vulkan para archivos; OpenVINO GenAI para la NPU | Aceptada |
| [005](005-llama-cpp-con-json-schema.md) | llama.cpp con Vulkan y salida restringida por JSON Schema | Aceptada |
| [006](006-sqlite-fts5.md) | SQLite con FTS5 como única base de datos | Aceptada |
| [007](007-ffmpeg-binario-lgpl.md) | FFmpeg como binario LGPL externo | Aceptada |
| [008](008-windows-primero-ubuntu-despues.md) | Windows primero (v1.0), Ubuntu después (v1.1) | Aceptada |
| [009](009-mit-y-modelos-descargados.md) | Código bajo MIT; modelos descargados, nunca incluidos | Aceptada |
| [010](010-desarrollo-con-subagentes.md) | Desarrollo con subagentes de Claude Code, carpetas por agente e Issi como aprobador | Aceptada |
| [011](011-solo-audio-en-v1.md) | En la v1 se reproduce solo audio; video sincronizado al backlog | Aceptada |
| [012](012-sin-blanco-puro-paleta-del-gato.md) | Sin blanco puro en la interfaz; paleta del gato como tokens CSS | Aceptada |
| [013](013-bootstrap-obligatorio.md) | Bootstrap obligatorio: BootstrapFX + cuadrícula propia de 12 columnas | Aceptada |
| [014](014-ajustes-asr-fase-3.md) | Ajustes de transcripción tras el benchmark de la Fase 3: beam 1, VAD activado, hilos min(6, P + E/2) | Aceptada (provisional) |
| [015](015-ia-de-estudio-fase-4.md) | IA de estudio: Qwen3-4B-Instruct Q4_K_M, resumen por bloques de 10 min, un reintento a temperatura 0 y minutos ajustados a párrafos reales | Aceptada (provisional) |
| [016](016-grabacion-en-vivo-fase-5.md) | Grabación en vivo: frases por VAD en Java, `live_chunk` con `audio_ctx` recortado, proceso propio y cola detenida; NPU pendiente | Aceptada (provisional) |
| [017](017-v1-completa-fase-6.md) | v1 completa: PDF con PDFBox, DOCX escrito a mano sin docx4j, búsqueda global FTS5 agrupada por clase, primer arranque en 4 pasos | Aceptada |
| [018](018-instalador-windows-fase-7.md) | Instalador: jlink solo con módulos del JDK, librerías en la ruta de módulos, `voxnote.home`, MSVC estático, FFmpeg LGPL fijado; sin componente NPU en la v1.0 | Aceptada |
| [019](019-linux-xdg-y-deb-fase-8.md) | Linux: rutas XDG, carpeta de datos movible al siguiente arranque, `.deb` con `.desktop` propio y FFmpeg del sistema; NPU fuera | Aceptada |
| [020](020-enlaces-y-traduccion-v1-2.md) | v1.2: clases desde un enlace con yt-dlp incluido y actualizable; traducción al español con el LLM de estudio en lotes numerados | Aceptada |
