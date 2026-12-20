# ADR-008: Windows primero (v1.0), Ubuntu después (v1.1)

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

El equipo de referencia y la mayoría de los estudiantes usan Windows 11. Issi también usa Ubuntu 24.04.

## Decisión

La v1.0 apunta a Windows 11 x64 (MSI). La v1.1 agrega Ubuntu 24.04 (.deb, Vulkan y CPU; NPU si hay driver). El código evita supuestos de plataforma desde el inicio y el CI ya compila en ambos.

## Alternativas consideradas

- **Multiplataforma desde la v1.0:** Retrasa el lanzamiento por empaquetado y drivers.

## Consecuencias

- Rutas con `%LOCALAPPDATA%` en Windows y XDG en Linux.
- macOS queda en el backlog.
