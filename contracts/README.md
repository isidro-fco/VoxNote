# Contratos de VoxNote

Esta carpeta es la **fuente de verdad** de todo lo que cruza un límite entre procesos o entre la app y el LLM (ROADMAP §7 y §9.3). Regla de `CLAUDE.md`: *contratos primero*. Ningún agente implementa un mensaje o una salida que no esté aquí.

| Carpeta | Qué define |
|---|---|
| `ipc/common.schema.json` | Definiciones compartidas: `v`, `id`, dispositivos, códigos de error |
| `ipc/commands/*.schema.json` | Un esquema por comando Java → motor (`hello`, `probe`, `ping`, `load_model`, `transcribe`, `live_chunk`, `generate`, `cancel`, `unload`, `shutdown`) |
| `ipc/events/*.schema.json` | Un esquema por evento motor → Java (`ready`, `devices`, `pong`, `model_loaded`, `progress`, `segment`, `token`, `done`, `canceled`, `unloaded`, `error`) |
| `models/catalog.schema.json` | Catálogo de modelos `models.json` (§8.4): URL fijada, SHA-256, tamaño, licencia (solo MIT o Apache-2.0) y dispositivos. El catálogo vive en `app/src/main/resources/dev/voxnote/models/models.json` |
| `llm/*.schema.json` | Salidas del LLM: `extract` (por bloque), `summary` (resumen final) y `quiz` (repaso). Se convierten en gramática de llama.cpp |
| `examples/` | Mensajes y salidas de ejemplo; las pruebas verifican que todos sean válidos |

## Reglas del protocolo v1

- Transporte: stdin/stdout del proceso hijo, **un objeto JSON por línea** (UTF-8). stderr solo para logs.
- Todo mensaje lleva `v: 1` e `id`. Respuestas y eventos repiten el `id` de su comando.
- Si una línea no se puede leer, el motor responde `error` con `id: "-"` y `code: "INTERNAL"`.
- El audio nunca viaja por el canal: se pasa la ruta del WAV.
- `ping`/`pong` no estaban en la tabla de §7.2; se agregaron para el ping de vida de §7.5.
- `deviceInfo.index` y `load_model.options.gpu_index` (opcionales) eligen la tarjeta gráfica cuando hay más de una (Fase 3).

## Cambios

Cambiar un contrato es un cambio de API: lo propone el agente dueño, lo aprueba el `arquitecto` y, si rompe compatibilidad, sube `v` y se documenta en un ADR.
