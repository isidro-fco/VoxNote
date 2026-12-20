# Prueba en una instalación limpia de Windows 11

El workflow `release.yml` ya instala y desinstala el MSI en silencio y revisa que los motores y FFmpeg arranquen. Esta lista cubre lo que el CI **no** puede probar: pantalla, micrófono, tarjeta gráfica y la experiencia de alguien que instala por primera vez.

**Equipo:** Windows 11 recién instalado (o una máquina virtual con *snapshot*), sin Java, sin Visual C++ redistribuible y sin FFmpeg. Mejor si es el Core Ultra 5 225H con Arc 130T.

Marca cada punto y anota la versión de Windows y el equipo.

## Instalar

- [ ] El `.sha256` del release coincide con `Get-FileHash VoxNote-1.0.0.msi -Algorithm SHA256`.
- [ ] SmartScreen avisa (instalador sin firma) y «Ejecutar de todas formas» funciona.
- [ ] El asistente muestra la licencia MIT, deja elegir carpeta y preguntar por el acceso directo.
- [ ] Hay acceso directo en el escritorio y en Inicio → VoxNote, ambos con el ícono del gato.
- [ ] `C:\Program Files\VoxNote\legal\` tiene los textos de licencias.

## Primer arranque

- [ ] La app abre en menos de 5 s desde el acceso directo, sin consola negra.
- [ ] El primer arranque muestra los 4 pasos; el paso 2 detecta la tarjeta gráfica (Vulkan) o dice que usará el procesador.
- [ ] Se descarga el modelo recomendado con barra de progreso; pausar y reanudar funciona.
- [ ] Se crea la primera materia.
- [ ] `%LOCALAPPDATA%\VoxNote\logs\voxnote.log` existe y dice dónde encontró `voxnote-asr`, `voxnote-llm` y `ffmpeg` (todos dentro de `Program Files\VoxNote`).

## Flujos

- [ ] Importar un MP4 y un MP3: se transcriben y se abren con audio sincronizado.
- [ ] Grabar 2 minutos en vivo con el micrófono de la laptop: Windows pide permiso de micrófono, el texto aparece y la clase se guarda.
- [ ] Descargar «Resumen y repaso», generar el resumen de una clase y repasar.
- [ ] Buscar con y sin tildes; abrir un resultado salta al minuto.
- [ ] Exportar PDF, DOCX, TXT y SRT y abrirlos (Edge, Word o LibreOffice, Bloc de notas, VLC).
- [ ] Sin internet (modo avión): todo lo anterior sigue funcionando, salvo descargar modelos.
- [ ] Ventana a 720 px y maximizada en 1920 px: nada cortado.

## Actualizar y desinstalar

- [ ] Instalar encima un MSI con versión mayor reemplaza la app sin perder clases.
- [ ] Desinstalar quita `Program Files\VoxNote` y los accesos directos, y **no** borra `%LOCALAPPDATA%\VoxNote`.

## Resultado

| Fecha | Equipo | Windows | Resultado | Notas |
|---|---|---|---|---|
| | | | | |
