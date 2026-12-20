# Cambios

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/). Versiones con [SemVer](https://semver.org/lang/es/).

## [1.1.0] - 2026-12-20

Llega Linux: paquete `.deb` para Ubuntu 24.04 y derivadas (Zorin OS 18, Linux Mint 22, Pop!_OS 24.04).

### Agregado

- **Paquete `.deb`** en `/opt/voxnote`, con acceso en el menú (Educación) y el ícono del gato agrupado en el dock. Instala FFmpeg de Ubuntu como dependencia.
- **Motores para Linux** con Vulkan; sin tarjeta gráfica compatible usan el procesador.
- **Cambiar la carpeta de datos** desde Configuración → Tus datos, por ejemplo a otro disco. El cambio se hace al volver a abrir VoxNote, sin perder nada si algo falla.

### Cambiado

- **Rutas XDG en Linux:** los datos siguen en `~/.local/share/voxnote`; los archivos temporales pasan a `~/.cache/voxnote` y los registros a `~/.local/state/voxnote/logs`.
- «Abrir carpeta» usa el administrador de archivos del escritorio (`xdg-open`), también en Wayland.

### Limitaciones conocidas

- La NPU sigue sin soporte (tampoco en Windows).
- El `.deb` necesita Ubuntu 24.04 o una derivada; para otras distribuciones no hay paquete todavía.

## [1.0.0] - 2026-12-20

Primera versión para Windows 10/11 de 64 bits.

### Agregado

- **Transcripción local** de audio y video con whisper.cpp: Vulkan si hay tarjeta gráfica compatible, si no el procesador. Tres niveles de precisión (Rápida, Balanceada y Máxima) y detección de voz para saltar silencios.
- **Grabación en vivo** con el micrófono: el texto aparece unos 2 s después de cada frase, Espacio marca momentos y la grabación se recupera si la app se cierra de golpe.
- **Pantalla de clase:** reproductor con onda, texto sincronizado (clic para saltar), edición con doble clic, velocidades de 0.75× a 2× y posición recordada.
- **Marcadores** («Viene en el examen» incluido) y **notas** ancladas a un minuto; pantalla con todos los marcadores.
- **Resumen y repaso con IA local** (llama.cpp con Qwen3 4B): puntos clave, términos, tareas y tarjetas de preguntas, cada uno con su minuto.
- **Búsqueda global** en transcripciones y notas, sin importar tildes, agrupada por clase.
- **Exportar** a PDF de apuntes, Word (DOCX), TXT y SRT.
- **Materias** con su propia pantalla.
- **Primer arranque** en 4 pasos y avisos claros: modelo faltante, espacio en disco y motor no encontrado.
- **Catálogo de modelos** con descarga verificada por SHA-256, pausa y reanudación, e instalación desde archivo sin internet.
- **Instalador MSI** con ícono, acceso directo y menú Inicio. Incluye el runtime de Java recortado, los motores y FFmpeg (LGPL).
- Manual de usuario, avisos de terceros con el texto completo de cada licencia y registros en `logs/` (7 días como máximo).

### Limitaciones conocidas

- La aceleración con la **NPU Intel (OpenVINO)** todavía no está; el instalador no trae ese componente.
- El instalador **no está firmado**: Windows SmartScreen pide confirmar la primera vez.
- Las metas de velocidad con tarjeta gráfica y el consumo de batería en vivo no se han medido en el equipo de referencia (Core Ultra 5 225H). Lo medido en un i3-1115G4 solo con procesador está en `docs/bench/` y en los ADR 014 a 016.
- Ubuntu llega en la v1.1.
