# Manual de VoxNote 1.2

VoxNote convierte tus clases en texto, resúmenes y tarjetas de repaso. Todo se procesa en tu computadora: tus audios, tus notas y la IA nunca salen de tu equipo. Solo se usa internet para descargar los modelos (una vez) y los enlaces que pegas, siempre que tú lo pidas.

![Recorrido por VoxNote](../design/demo.gif)

## Contenido

1. [Instalar](#1-instalar)
2. [Primer arranque](#2-primer-arranque)
3. [Transcribir una clase](#3-transcribir-una-clase)
4. [Grabar una clase en vivo](#4-grabar-una-clase-en-vivo)
5. [Estudiar una clase](#5-estudiar-una-clase)
6. [Resumen y repaso con IA](#6-resumen-y-repaso-con-ia)
7. [Buscar y marcadores](#7-buscar-y-marcadores)
8. [Exportar](#8-exportar)
9. [Configuración y modelos](#9-configuración-y-modelos)
10. [Atajos de teclado](#10-atajos-de-teclado)
11. [Tus datos](#11-tus-datos)
12. [Problemas frecuentes](#12-problemas-frecuentes)

## 1. Instalar

**Requisitos:** Windows 10 u 11 de 64 bits, o Ubuntu 24.04 o una derivada (Zorin OS 18, Linux Mint 22, Pop!_OS 24.04); 8 GB de memoria (16 GB recomendados para el resumen con IA) y unos 4 GB libres para los modelos.

### Windows

1. Descarga `VoxNote-1.1.0.msi` de la página de [versiones](https://github.com/isidro-fco/VoxNote/releases).
2. Opcional: revisa que el archivo esté completo comparando su huella con la del archivo `.sha256` publicado junto a él. En PowerShell:
   ```powershell
   Get-FileHash .\VoxNote-1.1.0.msi -Algorithm SHA256
   ```
3. Abre el `.msi` y sigue los pasos. Puedes elegir la carpeta y si quieres un acceso directo en el escritorio. VoxNote queda en el menú Inicio, en la carpeta **VoxNote**.

> Windows puede mostrar «Windows protegió tu PC» porque el instalador todavía no está firmado. Elige **Más información → Ejecutar de todas formas**.

El instalador trae todo lo necesario: Java, los motores de transcripción y de IA, y FFmpeg. No hace falta instalar nada más.

**Desinstalar:** Configuración de Windows → Aplicaciones → VoxNote → Desinstalar. Tus clases y modelos **no** se borran (ver [Tus datos](#11-tus-datos)).

### Ubuntu y derivadas

1. Descarga `voxnote_1.1.0_amd64.deb` y su `.sha256` de [versiones](https://github.com/isidro-fco/VoxNote/releases).
2. En una terminal, dentro de la carpeta de descargas:
   ```bash
   sha256sum -c voxnote_1.1.0_amd64.deb.sha256
   sudo apt install ./voxnote_1.1.0_amd64.deb
   ```
   `apt` también instala FFmpeg si no lo tienes.
3. Abre VoxNote desde el menú de aplicaciones, en **Educación**.

Para usar la tarjeta gráfica hace falta su driver Vulkan (Intel y AMD lo traen con Mesa; con NVIDIA, el driver propietario). Si no hay, VoxNote usa el procesador.

**Desinstalar:** `sudo apt remove voxnote`. Tus clases y modelos se quedan en `~/.local/share/voxnote`.

## 2. Primer arranque

![Primer arranque](../design/screens/onboarding-1300.png)

La primera vez, VoxNote te guía en 4 pasos:

1. **Bienvenida:** qué hace la app y que todo es local.
2. **Tu equipo:** qué aceleración encontró (tarjeta gráfica o procesador) y qué nivel de precisión te conviene.
3. **Modelos:** descarga el modelo recomendado. Muestra su tamaño y su licencia antes de descargar. Si no tienes internet, puedes instalarlo después desde un archivo.
4. **Tu primera materia:** escribe el nombre de una materia para empezar a ordenar tus clases.

## 3. Transcribir una clase

![Inicio](../design/screens/main-1300.png)

1. En **Inicio**, arrastra uno o varios archivos a la zona punteada, pulsa **Elegir archivos** o usa **Ctrl+O**. Sirve casi cualquier audio o video: MP3, WAV, M4A, AAC, FLAC, OGG, OPUS, MP4, MKV, MOV, WEBM y AVI.
2. Elige la materia (o crea una nueva) y el idioma de la clase.
3. El texto aparece mientras se transcribe. Puedes **Cancelar** o abrir la clase en cuanto haya texto.

Las clases se transcriben una por una. Si cierras VoxNote a la mitad, la transcripción sigue desde donde se quedó la próxima vez que la abras.

### Desde un enlace (YouTube y otros sitios)

1. En **Inicio**, pega el enlace en «o pega el enlace de un video» y pulsa **Importar enlace** (o **Enter**). También puedes arrastrar el enlace desde el navegador a la zona punteada.
2. Elige la materia. El idioma viene en **Detectar automáticamente** y la casilla **Traducir al español al terminar** viene marcada; cámbialos si quieres.
3. VoxNote baja **solo el audio**, lo transcribe y, si lo pediste, lo traduce. El archivo descargado se borra en cuanto ya no hace falta.

No se pueden bajar videos privados ni que piden iniciar sesión. Si un enlace que antes funcionaba deja de hacerlo, ve a **Configuración → Enlaces** y pulsa **Actualizar descargador**. Cada quien responde por lo que descarga: respeta los derechos de autor y los términos de cada sitio.

## 4. Grabar una clase en vivo

![Clase en vivo](../design/screens/live-1300.png)

1. En **Inicio**, pulsa **Grabar** en la tarjeta «Grabar clase en vivo» (o **Ctrl+R**).
2. Elige la materia. El texto aparece unos 2 segundos después de que el profesor termina cada frase.
3. Pulsa **Espacio** para marcar un momento importante.
4. Pulsa **Detener** al terminar. VoxNote guarda el audio y la clase, y si tienes el modelo de IA, prepara el resumen. Puedes pedir que la clase se vuelva a transcribir con más precisión.

Si la computadora se apaga a mitad de la grabación, al volver a abrir VoxNote se recupera lo grabado.

## 5. Estudiar una clase

![Clase transcrita](../design/screens/lesson-1300.png)

- **Clic en un párrafo** y el audio salta a ese momento. El párrafo que suena se resalta.
- **Doble clic** en un párrafo para corregir el texto.
- **Marcadores:** marca un párrafo (**M**) o márcalo como **«Viene en el examen»** (**E**). Inicio te recuerda los de examen.
- **Notas:** escribe notas ancladas al minuto que estás escuchando.
- **Buscar en la clase:** el buscador deja solo los párrafos que coinciden y resalta las palabras encontradas. En una clase traducida busca en el original y en la traducción: si la palabra está en la otra versión, esa versión aparece debajo del párrafo con la palabra resaltada.
- **Velocidad:** de 0.75× a 2×. VoxNote recuerda dónde te quedaste en cada clase.

### Traducir al español

![Clase traducida](../design/screens/translated-1300.png)

Si la clase está en otro idioma, arriba de la transcripción aparece **Traducir al español**. Usa el mismo modelo de **Resumen y repaso** (Configuración) y trabaja sin internet.

- Mientras traduce puedes seguir escuchando y leyendo la clase; los párrafos traducidos aparecen solos.
- Elige cómo ver el texto: **Original**, **Español** o **Ambos** (la traducción va debajo de cada párrafo).
- Si un párrafo no se pudo traducir, o lo corriges con doble clic, pulsa **Traducir lo que falta**: solo se traducen esos.
- En una computadora sin tarjeta gráfica, traducir tarda más que resumir, porque la IA escribe todo el texto de nuevo.

## 6. Resumen y repaso con IA

| Resumen | Repaso |
|---|---|
| ![Resumen](../design/screens/summary-1300.png) | ![Repaso](../design/screens/review-1300.png) |

Necesitas el modelo **Resumen y repaso** (Configuración). Luego, en la pestaña **Resumen** de la clase, pulsa **Generar resumen**:

- **Puntos clave**, **términos** y **tareas y avisos**, cada uno con el minuto donde se dijo: haz clic para escucharlo.
- **Repasar clase** abre tarjetas de preguntas. Responde, voltea la tarjeta y marca si la sabías. Cada respuesta te lleva al minuto de la clase donde se explica.

En una computadora sin tarjeta gráfica el resumen de una clase de una hora puede tardar varios minutos. Puedes seguir usando la app mientras tanto. Mientras trabaja, la pestaña **Resumen** muestra qué está haciendo, el tiempo que lleva y las últimas palabras que escribe; si un paso tarda, avisa que sigue trabajando.

## 7. Buscar y marcadores

![Buscar](../design/screens/search-1300.png)

- **Buscar** (menú o **Ctrl+Shift+F**): busca en todas tus transcripciones, sus traducciones al español y tus notas, sin importar tildes ni mayúsculas. Los resultados se agrupan por clase y los que vienen de una traducción llevan la etiqueta «Traducción»; un clic te lleva al minuto exacto.
- El buscador de una clase también encuentra los párrafos por su traducción y resalta la palabra en cualquier vista (Original, Español o Ambos).
- **Marcadores**: todos tus marcadores juntos, por materia y clase. Con **Solo examen** ves solo lo que viene en el examen.
- **Materias**: en la barra lateral, haz clic en una materia para ver todas sus clases.

## 8. Exportar

En una clase, abre **Exportar** y elige el formato:

| Formato | Qué incluye |
|---|---|
| **PDF de apuntes** | Portada, resumen, términos, tareas, tus notas, marcadores y la transcripción con sus minutos |
| **Word (DOCX)** | La transcripción con un encabezado cada 5 minutos, lista para editar |
| **Texto (TXT)** | Solo el texto |
| **Subtítulos (SRT)** | Para ver el video de la clase con subtítulos |
| **Texto en español (TXT)** y **Subtítulos en español (SRT)** | Lo mismo, con la traducción. Solo aparecen si la clase está traducida; un párrafo sin traducir sale en su idioma original |

## 9. Configuración y modelos

![Configuración](../design/screens/settings-1300.png)

**Precisión de la transcripción:**

| Nivel | Modelo | Tamaño | Cuándo usarlo |
|---|---|---|---|
| Rápida | Whisper base | 57 MB | Computadoras con poca memoria o para repasar rápido |
| Balanceada (recomendada) | Whisper small | 181 MB | El equilibrio entre velocidad y precisión |
| Máxima | Whisper large-v3-turbo | 547 MB | La más precisa; necesita más memoria y tarda más sin tarjeta gráfica |

- **Resumen y repaso:** Qwen3 4B Instruct, 2.3 GB.
- **¿Sin internet?** Con **Instalar desde archivo…** puedes instalar un modelo que ya tengas, por ejemplo en una USB. VoxNote lo reconoce por su huella SHA-256.
- Las descargas se pueden pausar y reanudar.
- **Tus datos:** muestra la carpeta de datos y cuánto ocupan los modelos y el audio.
- **Acerca de:** versión y licencias.

## 10. Atajos de teclado

| Atajo | Acción |
|---|---|
| Espacio | Reproducir o pausar (en vivo: marcar el momento) |
| ← / → | Atrás o adelante 10 s |
| M | Marcar el párrafo activo |
| E | Marcar «Viene en el examen» |
| N | Nueva nota en el minuto actual |
| [ / ] | Bajar o subir la velocidad |
| Ctrl+F | Buscar en la clase |
| Ctrl+Shift+F | Buscar en todas las clases |
| Ctrl+O | Importar archivos |
| Ctrl+R | Grabar en vivo |

La lista completa está en Configuración → Atajos.

## 11. Tus datos

| Qué | Windows | Linux |
|---|---|---|
| Clases, audio y modelos (`voxnote.db`, `media/`, `models/`) | `%LOCALAPPDATA%\VoxNote` | `~/.local/share/voxnote` |
| Archivos temporales | `%LOCALAPPDATA%\VoxNote\tmp` | `~/.cache/voxnote` |
| Registros de la última semana, útiles si reportas un error | `%LOCALAPPDATA%\VoxNote\logs` | `~/.local/state/voxnote/logs` |

**Cambiar de lugar tus datos** (por ejemplo, a otro disco con más espacio): Configuración → Tus datos → **Cambiar carpeta…** y elige la carpeta. Si ya tiene archivos, VoxNote crea una carpeta `voxnote` dentro. Cierra VoxNote y ábrelo de nuevo: al arrancar mueve todo, te avisa dónde quedó y borra la carpeta vieja. Si algo falla, tus datos se quedan donde estaban. Mientras no reinicies puedes **Cancelar cambio**.

Desinstalar VoxNote **no** borra tus datos. Para empezar de cero, borra la carpeta a mano. Para respaldar tus clases, copia la carpeta de datos completa con VoxNote cerrado.

## 12. Problemas frecuentes

| Problema | Qué hacer |
|---|---|
| «Falta el modelo de transcripción» | Ve a Configuración y descarga un nivel, o instálalo desde un archivo |
| «No hay espacio suficiente en el disco» | Libera espacio; el mensaje dice cuánto hace falta |
| «No se encontró el motor…» | Vuelve a instalar VoxNote; un antivirus pudo haber borrado un archivo |
| La transcripción va lenta | Usa el nivel Balanceada o Rápida y actualiza el driver de tu tarjeta gráfica |
| El micrófono no graba | Windows: revisa en Privacidad → Micrófono que las apps de escritorio tengan permiso. Linux: elige el micrófono en Configuración → Sonido → Entrada |
| Un archivo no se importa | El mensaje dice el formato detectado; prueba convertirlo a MP3 o MP4 |
| «YouTube pide un componente (Deno)…» | Vuelve a instalar VoxNote (trae Deno). En Linux también sirve instalar Deno o Node 22 o más nuevo. Configuración → Enlaces dice cuál se está usando |
| «El sitio rechazó la descarga» o un enlace deja de bajar | Configuración → Enlaces → **Actualizar descargador** y vuelve a intentarlo con **Continuar** |
| «El video es privado o pide iniciar sesión» | VoxNote no baja esos videos; si tienes el archivo, impórtalo con **Elegir archivos** |
| No aparece «Traducir al español» | La clase ya está en español, o falta el modelo de Resumen y repaso (Configuración) |

Si encuentras un error, abre un *issue* en <https://github.com/isidro-fco/VoxNote/issues> y adjunta el archivo más reciente de la carpeta de registros (no contiene tu audio ni tus transcripciones).
