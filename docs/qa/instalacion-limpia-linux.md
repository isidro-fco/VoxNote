# Prueba del `.deb` en Ubuntu 24.04

El job `deb` de `release.yml` instala y desinstala el paquete en un Ubuntu 24.04 limpio sin pantalla. Esta lista es para el equipo real (Ubuntu 24.04 o una derivada, como Zorin OS 18).

## Instalar

- [ ] `sha256sum -c voxnote_1.1.0_amd64.deb.sha256` dice `OK`.
- [ ] `sudo apt install ./voxnote_1.1.0_amd64.deb` instala también `ffmpeg` si faltaba.
- [ ] VoxNote aparece en el menú de aplicaciones (Educación) con el ícono del gato.
- [ ] Al abrirla, el dock muestra **un solo** ícono del gato (no un ícono genérico de Java).

## Rutas XDG

- [ ] `~/.local/share/voxnote/` tiene `voxnote.db`, `media/` y `models/`.
- [ ] `~/.cache/voxnote/tmp/` se usa al transcribir y queda vacío al terminar.
- [ ] `~/.local/state/voxnote/logs/voxnote.log` dice que `voxnote-asr` y `voxnote-llm` están en `/opt/voxnote/lib/engines/` y que usa `/usr/bin/ffmpeg`.
- [ ] Configuración → Tus datos → **Abrir carpeta** abre el administrador de archivos.
- [ ] **Cambiar carpeta…** a otro disco (por ejemplo `/mnt/...`): al cerrar y abrir VoxNote aparece «Tus datos ahora están en …», las clases siguen ahí y la carpeta vieja ya no existe.

## Flujos

- [ ] Importar un MP4: se transcribe y se reproduce sincronizado (el audio suena por PipeWire).
- [ ] Grabar 2 minutos en vivo con el micrófono.
- [ ] Generar resumen y repasar.
- [ ] Exportar PDF y DOCX y abrirlos con el visor de documentos y LibreOffice.
- [ ] En el paso 2 del primer arranque aparece la tarjeta gráfica (Vulkan) si `vulkaninfo --summary` la muestra.

## Desinstalar

- [ ] `sudo apt remove voxnote` quita `/opt/voxnote` y el acceso del menú, y **no** borra `~/.local/share/voxnote`.

## Resultado

| Fecha | Equipo | Distribución | Resultado | Notas |
|---|---|---|---|---|
| | | | | |
