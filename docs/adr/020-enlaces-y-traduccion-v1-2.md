# ADR-020: Clases desde un enlace (yt-dlp) y traducción al español con la IA local

- **Estado:** Aceptada
- **Fecha:** 2026-12-20
- **Versión:** 1.2

## Contexto

Issi pidió que la siguiente versión pudiera **traducir, sin salir del equipo, un video o audio a partir de un enlace**. Eligió dos cosas:

- **Sitios:** YouTube y similares, no solo enlaces directos a un archivo.
- **Idiomas:** de cualquier idioma al español, mostrando el original y la traducción lado a lado.

Hasta la v1.1, la única red en tiempo de ejecución era la descarga de modelos (`ModelManager`, ADR-009).

## Decisión

### Enlaces

- **yt-dlp** (Unlicense) baja el audio. Va **incluido** en el MSI y en el DEB como binario independiente (`yt-dlp.exe`, `yt-dlp_linux`), de una versión fijada con su SHA-256 en `release.yml`. Junto a él van su `LICENSE` y su `THIRD_PARTY_LICENSES.txt`.
  - Los binarios de yt-dlp traen Python y otras librerías, cada una con su licencia; en Linux una de ellas es GNU Readline (GPL-3.0). yt-dlp es un **programa aparte** que VoxNote ejecuta como proceso, igual que FFmpeg; VoxNote no lo enlaza. Por eso puede ir en el mismo instalador sin cambiar la licencia MIT de VoxNote.
  - No se usa el paquete `yt-dlp` de Ubuntu 24.04: es de 2024 y ya no descarga de YouTube.
- **JavaScript para YouTube (1.2.1):** YouTube pide resolver desafíos en JavaScript; sin un runtime contesta muchas descargas con HTTP 403. Los binarios de yt-dlp ya traen los scripts (yt-dlp-ejs), pero no el runtime.
  - El instalador incluye **Deno** (MIT, el runtime que recomienda yt-dlp; ejecuta el código sin acceso a archivos ni a la red), versión fijada con su SHA-256 en `release.yml`, en `yt-dlp/` junto a yt-dlp. Suma unos 43 MB comprimidos.
  - `JsRuntime` busca, en orden: el Deno incluido, Deno en el PATH o en `~/.deno/bin`, y Node 22 o más nuevo en el PATH, en nvm (`~/.nvm/versions/node`, el más nuevo), en `/usr/local/bin`, `/usr/bin` o `%ProgramFiles%\nodejs`. Un acceso del menú no hereda el PATH de nvm, por eso se busca ahí directamente. El elegido se pasa con `--no-js-runtimes --js-runtimes <nombre>:<ruta>`.
  - Si no hay ninguno, el error lo dice («YouTube pide un componente (Deno)…») y Configuración → Enlaces muestra «Falta Deno».
  - Medido en el equipo de pruebas: con Node 24 yt-dlp resolvió el desafío («Solving JS challenges using node»). El Deno incluido no se pudo ejecutar aquí (el entorno no permite correr binarios de terceros descargados); lo prueba el job del release.
- **Solo el audio**, con `-f "bestaudio[audio_channels<=?2]/bestaudio/best"`: máximo 2 canales (o sin dato). Con un runtime, YouTube ofrece pistas de 6 canales marcadas «high» que triplican la descarga, y `-S ach:2` no bastaba porque la calidad pesa más en el orden. Medido: Big Buck Bunny pasa de 30.8 MB (6 canales) a 10.2 MB (Opus estéreo), y un solo elemento aunque el enlace sea de una lista (`--no-playlist --playlist-items 1`). Los argumentos llevan `--ignore-config` y el enlace va después de `--`, para que nada pegado se tome como opción. Solo se aceptan enlaces `http(s)`.
- **Flujo:** un trabajo nuevo, `DOWNLOAD`, va antes de los de siempre: `DOWNLOAD → PREPARE_AUDIO → TRANSCRIBE`.
  - El título del video reemplaza al provisional ("Video de youtube.com") en cuanto se conoce.
  - Antes de bajar se piden 300 MB libres. Si yt-dlp informa el tamaño, se pide el triple: la descarga, el WAV y la copia para reproducir.
  - El archivo descargado se **borra** en cuanto existe la copia `.m4a`, porque un enlace se puede volver a bajar.
  - Si la descarga falla, la clase queda como "No se pudo terminar" y "Continuar" vuelve a descargarla.
  - Los errores de yt-dlp se traducen a mensajes en español: video privado o con inicio de sesión, no disponible en el país, sin conexión, sitio que rechaza la descarga (sugiere actualizar), video borrado, sin espacio.
- **Actualizar:** los sitios cambian seguido y yt-dlp se vuelve viejo en semanas. Configuración → Enlaces muestra la versión y tiene "Actualizar descargador". Ese botón copia el binario incluido a `<datos>/tools/` (la carpeta de instalación puede ser de solo lectura) y corre `yt-dlp -U` ahí. Desde entonces se usa esa copia.
- **Red:** la regla de `CLAUDE.md` pasa a ser "nada de red en tiempo de ejecución, salvo `ModelManager` y la descarga de un enlace que pega el usuario". Ninguna de las dos ocurre sin que el usuario la pida.

### Traducción

- **El mismo modelo de la IA de estudio** (Qwen3-4B-Instruct, ADR-015) traduce; no hace falta otro modelo. Whisper solo traduce al inglés, así que no sirve para esto.
- **Idioma de origen:** al importar un enlace, el idioma por defecto es "Detectar automáticamente". La lista de idiomas al importar crece de 3 a 11 opciones (whisper es multilingüe). La traducción usa el idioma detectado, o el elegido si no se detectó. Una clase en español no se traduce.
- **Lotes numerados:** los párrafos van en lotes de hasta unos 1,600 caracteres y 20 párrafos, cada uno como `[n] texto`.
  - El contrato `contracts/llm/translate.schema.json` pide `{"items":[{"n","text"}]}`. En cada lote el esquema se ajusta a **exactamente** tantos elementos como párrafos, y `n` va de 1 a ese número.
  - La app comprueba que cada número vuelva una sola vez. Así una traducción nunca cae en el párrafo equivocado y los minutos siguen siendo los del original.
- **Si falla:** se reintenta una vez a temperatura 0, igual que el resumen. Si aún falla, el lote se traduce **párrafo por párrafo**, y un párrafo que sigue fallando se deja para después. La app lo avisa ("Falta traducir N párrafos") y ofrece "Traducir lo que falta".
- **Guardado por lote** en `segment_translation` (migración `V002`):
  - Una traducción cancelada o interrumpida sigue donde se quedó.
  - Un trigger borra la traducción de un párrafo cuando el usuario lo corrige, así que solo ese se vuelve a traducir.
  - La tabla `translation` guarda el modelo, el idioma de origen y la versión del prompt (`translate.v1`). Si el prompt cambia de versión, la clase se traduce de nuevo.
- **Cuándo:** "Traducir al español al terminar" en el diálogo de importación (activado para enlaces, apagado para archivos) pone en cola `TRANSLATE` después de la transcripción y del resumen. También está el botón "Traducir al español" en la pantalla de la clase. La clase sigue `READY` mientras se traduce: se puede leer y escuchar.
- **Nunca Whisper y el LLM a la vez** (ROADMAP §11.2): la traducción descarga el modelo de voz antes de cargar el LLM, igual que el resumen.
- **Interfaz:** en la transcripción, "Original · Español · Ambos". Una clase traducida abre en Español. En Ambos, la traducción va bajo cada párrafo con un borde de color. Un párrafo sin traducir se muestra en el idioma original, en gris. Exportar suma "Texto en español (TXT)" y "Subtítulos en español (SRT)".

## Consecuencias

- yt-dlp suma unos 24 MB al MSI (`yt-dlp.exe`) y unos 41 MB al DEB (`yt-dlp_linux`).
- La traducción tarda más que el resumen: el LLM escribe tantos tokens como el texto original.
- **Medición real** (`LinkTranslationRealIT`, i3-1115G4 solo con el procesador, unos 2.5 GB de RAM libres, contexto 2048, video de 19 s en inglés):
  - Descarga 2 s, transcripción 13 s con idioma detectado `en`, traducción 92–107 s.
  - La traducción fue de unos 1.2 tokens/s: con tan poca memoria libre, el sistema mueve el modelo entre memoria y disco. Con ese ritmo, una clase de una hora tardaría horas en este equipo. Hay que medirlo en el Ultra 5 con la gráfica y 16 GB.
  - Calidad: 4 de 4 párrafos traducidos y en su lugar, español natural. Hubo dos errores del modelo de 4B: "trunks" quedó como "troncos" (era "trompas") y "pretty much" quedó sin traducir. Mejorar el prompt con reglas generales no los corrigió. Un modelo más grande para "Máxima" queda pendiente.
- Descargar de un sitio puede ir contra sus términos de uso, y el contenido puede tener derechos de autor. El manual dice que cada quien responde por lo que baja. VoxNote no evade protecciones: no descarga videos privados ni con inicio de sesión, ni usa cookies del navegador.
- **Búsqueda en las traducciones** (migración `V003`): índice FTS5 `segment_translation_fts`, con el mismo tokenizador sin tildes que `segment_fts`, sincronizado con triggers. La migración indexa las traducciones que ya existían.
  - La búsqueda global suma los resultados de tipo `TRANSLATION`, con la etiqueta «Traducción» y el minuto del párrafo. Si el original y la traducción coinciden, el párrafo sale una sola vez, con la mejor coincidencia.
  - El buscador de una clase también encuentra los párrafos por su traducción y resalta las palabras en el texto. `TextMatch` aplica las mismas reglas que la consulta FTS5 (sin tildes, palabras completas, la última como prefijo); `Fts` usa sus mismos términos. En «Original» y «Español», si solo la versión que no se ve tiene todas las palabras buscadas, esa versión aparece bajo el párrafo, con las palabras resaltadas.
