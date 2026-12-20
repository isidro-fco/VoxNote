# ADR-009: Código bajo MIT; modelos descargados, nunca incluidos

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

El proyecto es abierto. Los pesos de los modelos son grandes y tienen sus propias licencias.

## Decisión

El código de VoxNote es MIT. Los modelos se descargan (o se instalan desde archivo) con verificación SHA-256, mostrando tamaño y licencia antes de confirmar. Nunca se suben al repositorio.

## Alternativas consideradas

- **Incluir los modelos en el instalador:** Instalador de varios GB y licencias mezcladas.

## Consecuencias

- `.gitignore` bloquea `*.bin`, `*.gguf`, etc.
- El LLM elegido debe ser Apache-2.0 o MIT.
