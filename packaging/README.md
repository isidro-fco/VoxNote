# Empaquetado

| Qué | Comando | Resultado |
|---|---|---|
| Carpeta ejecutable (cualquier SO, para probar) | `./gradlew :app:jpackageImage` | `app/build/jpackage/image/VoxNote/` |
| Instalador | `./gradlew :app:jpackageInstaller -Pvoxnote.ffmpegDir=<carpeta>` | MSI en Windows, DEB en Linux, en `app/build/jpackage/installer/` |
| Íconos | `./gradlew :app:exportIcons` | `packaging/icons/voxnote.ico` y `voxnote.png` |

Antes, compila los motores en modo release (`windows-vulkan-release` y `windows-llm-vulkan-release`, o los `linux-*`). Opciones:

- `-Pvoxnote.asrDir=<carpeta con voxnote-asr>` y `-Pvoxnote.llmDir=<carpeta con voxnote-llm>`. Por omisión se usan los presets `*-cpu-release`.
- `-Pvoxnote.ffmpegDir=<carpeta con ffmpeg(.exe)>`. Es obligatoria para el MSI. En Linux el `.deb` depende del paquete `ffmpeg`.

Los MSI de los releases salen de `.github/workflows/release.yml` (un tag `v*` o a mano). Las decisiones están en `docs/adr/018-instalador-windows-fase-7.md`.

`licenses/` guarda los textos completos de las licencias que no vienen dentro de los jars. Se copian a `legal/licenses/` en la instalación.
