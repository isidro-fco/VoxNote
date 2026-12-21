# Cambios

Formato basado en [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/). Versiones con [SemVer](https://semver.org/lang/es/).

## [1.2.2] - 2026-12-20

### Cambiado

- **El resumen muestra que está trabajando:** qué hace la IA («Leyendo el texto · 45 %» o «Escribiendo · 214 palabras · 41 por minuto»), el tiempo que lleva, y las últimas palabras que está escribiendo. La barra avanza dentro de cada paso, no solo al terminarlo. Si pasan 20 s sin novedades, avisa que sigue trabajando y que sin tarjeta gráfica algunos pasos tardan más.
- Se quitó la etiqueta con el tamaño de la ventana de la esquina superior derecha. En ventanas anchas tampoco queda la barra superior vacía.

## [1.2.1] - 2026-12-20

### Corregido

- **Los enlaces de YouTube fallaban con «El sitio rechazó la descarga».** YouTube ahora pide resolver un desafío en JavaScript y la 1.2.0 no traía con qué. El instalador incluye Deno (MIT) para yt-dlp; si falta, VoxNote usa Deno o Node 22+ instalados en tu computadora (también los de nvm).
- Configuración → Enlaces dice qué se usa para YouTube, o avisa si falta.
- Se baja el audio en estéreo o mono: una pista de 6 canales triplicaba la descarga sin servir para una clase.

## [1.2.0] - 2026-12-20

Clases desde un enlace y traducción al español, sin que el texto salga de tu equipo.

### Agregado

- **Importar desde un enlace** de YouTube y otros sitios: pega el enlace en Inicio (o arrástralo) y VoxNote baja solo el audio, lo transcribe y lo resume como cualquier clase. Incluye yt-dlp.
- **Traducir al español** con la IA de estudio que ya tienes, sin internet: botón «Traducir al español» en la clase, o la casilla «Traducir al español al terminar» al importar. La transcripción se ve en «Original», «Español» o «Ambos».
- Si un párrafo no se pudo traducir o lo corriges, «Traducir lo que falta» traduce solo esos.
- **Exportar** el texto y los subtítulos en español (TXT y SRT).
- **Buscar** también encuentra los párrafos por su traducción, con la etiqueta «Traducción», tanto en todas las clases como dentro de una clase.
- **El buscador de una clase resalta las palabras encontradas.** Si solo la otra versión tiene la palabra (la traducción en «Original», o el original en «Español»), esa versión aparece debajo del párrafo.
- **Más idiomas al importar:** francés, portugués, alemán, italiano, japonés, chino, coreano y ruso, además de español, inglés y la detección automática.
- **Configuración → Enlaces:** versión del descargador y botón «Actualizar descargador», porque los sitios cambian seguido.

### Cambiado

- La base de datos pasa a la versión 3 al abrir VoxNote; tus clases se conservan.
- VoxNote usa internet para descargar modelos y, ahora, los enlaces que pegas, siempre que tú lo pidas.

### Limitaciones conocidas

- Solo se traduce al español.
- No baja videos privados ni que piden iniciar sesión.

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
