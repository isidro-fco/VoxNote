# ADR-005: llama.cpp con Vulkan y salida restringida por JSON Schema

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

El resumen y el repaso deben ser datos estructurados con minutos reales; un LLM libre puede salirse del formato o inventar.

## Decisión

`voxnote-llm` usa llama.cpp (Vulkan + CPU). Cada `generate` recibe un JSON Schema de `contracts/llm/`, que se convierte en gramática para que el modelo no pueda responder fuera de formato. Cada `at_ms` se ajusta al segmento real más cercano.

## Alternativas consideradas

- **Pedir JSON en el prompt y validar después:** Fallas frecuentes con modelos de 3–4B.
- **Ollama u otro servidor:** Proceso extra, puertos y menos control del ciclo de vida.

## Consecuencias

- 100 % de salidas válidas por construcción; aun así se validan.
- Los prompts se versionan (`summary.v1`) y la versión se guarda con el resultado.
