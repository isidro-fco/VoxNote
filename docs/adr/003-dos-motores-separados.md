# ADR-003: Dos motores separados: voxnote-asr y voxnote-llm

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

whisper.cpp y llama.cpp traen cada uno su propia copia de `ggml`. En un mismo binario los símbolos chocan. Además, el LLM ocupa ~2.5 GB que conviene liberar en cuanto termina.

## Decisión

Se construyen dos ejecutables: `voxnote-asr` (whisper.cpp + OpenVINO GenAI) y `voxnote-llm` (llama.cpp). `engines/cmake/Dependencies.cmake` falla a propósito si se intenta enlazar ambos en el mismo árbol.

## Alternativas consideradas

- **Un solo motor con ggml compartido:** Exige parchar uno de los dos proyectos en cada actualización.
- **Cargar ambos como bibliotecas dinámicas aisladas:** Frágil entre plataformas y no libera memoria al cerrar.

## Consecuencias

- `voxnote-llm` se cierra 60 s después de su último trabajo.
- Cada motor se actualiza por separado (submódulos fijados).
