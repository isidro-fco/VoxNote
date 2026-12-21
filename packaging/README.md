# Empaquetado

| Qué | Comando | Resultado |
|---|---|---|
| Carpeta ejecutable (cualquier SO, para probar) | `./gradlew :app:jpackageImage` | `app/build/jpackage/image/VoxNote/` |
| Instalador | `./gradlew :app:jpackageInstaller -Pvoxnote.ytdlpDir=<carpeta> [-Pvoxnote.ffmpegDir=<carpeta>]` | MSI en Windows, DEB en Linux, en `app/build/jpackage/installer/` |
| Íconos | `./gradlew :app:exportIcons` | `packaging/icons/voxnote.ico` y `voxnote.png` |

Antes, compila los motores en modo release (`windows-vulkan-release` y `windows-llm-vulkan-release`, o los `linux-*`). Opciones:

- `-Pvoxnote.asrDir=<carpeta con voxnote-asr>` y `-Pvoxnote.llmDir=<carpeta con voxnote-llm>`. Por omisión se usan los presets `*-cpu-release`.
- `-Pvoxnote.ffmpegDir=<carpeta con ffmpeg(.exe)>`. Es obligatoria para el MSI. En Linux el `.deb` depende del paquete `ffmpeg`.
- `-Pvoxnote.ytdlpDir=<carpeta>` (v1.2, ADR-020): obligatoria para los dos instaladores. La carpeta lleva `yt-dlp.exe` (Windows) o `yt-dlp` (Linux, el binario `yt-dlp_linux` renombrado), más `LICENSE` y `THIRD_PARTY_LICENSES.txt`. También puede llevar `deno(.exe)` y `LICENSE-deno.md` (v1.2.1): sin Deno, YouTube rechaza muchas descargas salvo que la computadora tenga Deno o Node 22+. `release.yml` los baja de una versión fijada y comprueba su SHA-256. Para la carpeta ejecutable (`jpackageImage`) es opcional: sin ella, la app usa el `yt-dlp` del PATH.

Los MSI de los releases salen de `.github/workflows/release.yml` (un tag `v*` o a mano). Las decisiones están en `docs/adr/018-instalador-windows-fase-7.md`.

`licenses/` guarda los textos completos de las licencias que no vienen dentro de los jars. Se copian a `legal/licenses/` en la instalación.
