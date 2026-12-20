# Avisos de terceros

VoxNote se distribuye bajo la licencia MIT (ver `LICENSE`). Incluye o usa los siguientes componentes de terceros, cada uno bajo su propia licencia. Esta lista se completa en la Fase 7 (ROADMAP §15) con el texto íntegro de cada licencia.

## Incluidos en el código o en la app

| Componente | Versión | Licencia | Uso |
|---|---|---|---|
| OpenJFX (JavaFX) | 25.0.5 | GPL-2.0 con Classpath Exception | Interfaz |
| BootstrapFX | 0.4.0 | MIT | Clases de componentes estilo Bootstrap |
| Jackson Databind | 2.23.1 | Apache-2.0 | JSON del protocolo y configuración |
| SQLite JDBC (xerial) | 3.55.0.0 | Apache-2.0 | Base de datos |
| SLF4J | 2.0.20 | MIT | Logs |
| Logback | 1.6.10 | EPL-1.0 / LGPL-2.1 | Logs |
| Plus Jakarta Sans | — | SIL OFL 1.1 (`app/src/main/resources/dev/voxnote/fonts/OFL-PlusJakartaSans.txt`) | Tipografía |
| JetBrains Mono | — | SIL OFL 1.1 (`app/src/main/resources/dev/voxnote/fonts/OFL-JetBrainsMono.txt`) | Tiempos y códigos |
| whisper.cpp | v1.9.6 (submódulo) | MIT | Motor de transcripción |
| llama.cpp | b13537 (submódulo) | MIT | Motor de resúmenes |
| nlohmann/json | 3.12.0 | MIT | JSON en los motores |
| Apache PDFBox (con FontBox, PDFBox-IO y Commons Logging) | 3.0.8 | Apache-2.0 | Exportar «PDF de apuntes» |

## Se agregarán en fases posteriores

| Componente | Licencia | Fase |
|---|---|---|
| FFmpeg (compilación sin componentes GPL, binario aparte) | LGPL-2.1+ | 1 |
| OpenVINO / OpenVINO GenAI (componente opcional) | Apache-2.0 | 5 |

## Solo para desarrollo y pruebas (no se distribuyen)

JUnit 6 (EPL-2.0), AssertJ (Apache-2.0), ArchUnit (Apache-2.0), TestFX y Monocle (EUPL-1.1 / GPL-2.0 con Classpath Exception), json-schema-validator (Apache-2.0), Catch2 (BSL-1.0), Spotless y Google Java Format (Apache-2.0).

## Modelos de IA

Los modelos **no** se incluyen: se descargan con permiso explícito y su licencia se muestra antes de descargar. Whisper: MIT. El LLM de resúmenes debe ser Apache-2.0 o MIT (ADR-009).
