# ADR-015: IA de estudio de la Fase 4 (modelo, resumen por bloques y reintentos)

- **Estado:** Aceptada (provisional hasta medir en el equipo de referencia)
- **Fecha:** 2026-12-20

## Contexto

La Fase 4 pide elegir un LLM de 3–4B en Q4_K_M con licencia Apache-2.0 o MIT, generar resumen (4–8 puntos, términos, tareas) y 3–10 preguntas de repaso con minutos reales, y que una clase de 1 h quede lista en ≤ 2 min en el equipo de referencia (ROADMAP §8.2, §9.3, §13). ADR-005 ya fijó llama.cpp con la salida restringida por JSON Schema.

## Decisión

1. **Modelo: Qwen3-4B-Instruct-2507, Q4_K_M** (GGUF de unsloth, revisión `a06e946`, 2.5 GB, SHA-256 en el catálogo). Licencia Apache-2.0. Es la variante *instruct* sin modo de razonamiento: responde directo, sin bloques `<think>` que gastan tokens. Va en `models.json` como `kind: llm` y se descarga desde Configuración («Resumen y repaso»).
2. **Resumen por bloques** (§9.3): la transcripción se parte en bloques de ~10 min (máximo 16 000 caracteres), con cada párrafo como `[t=<ms>] texto`. Cada bloque da puntos, términos y tareas (`extract.v1`); después una sola llamada los une en el resumen (`summary.v1`) y otra escribe las preguntas a partir del resumen (`quiz.v1`). Así una clase larga nunca rebasa el contexto de 8192 tokens.
3. **Validación y un reintento.** La gramática garantiza la forma; `StudyParser` vuelve a revisar los conteos (≥ 4 puntos, 3–10 preguntas), quita repetidos y vacíos. Si falla, se repite una vez con temperatura 0; si vuelve a fallar, la clase queda lista con su transcripción y la pestaña Resumen ofrece «Reintentar».
4. **Minutos reales.** Cada `at_ms` se mueve al inicio del párrafo que lo contiene o al más cercano (`Timeline`), así ningún enlace lleva a un minuto inventado.
5. **Memoria.** Nunca corren Whisper y el LLM a la vez: el modelo de voz se descarga antes de cargar el LLM, y `voxnote-llm` se cierra 60 s después de su último trabajo (§7.5, §11.2).
6. **Encadenado.** Si el modelo está instalado, al terminar la transcripción la clase pasa a SUMMARIZING y se encola el resumen; si no, queda lista y la pestaña Resumen lleva a Configuración.
7. **Temperatura 0.2** con top-k 40 y top-p 0.95 en el primer intento, para frases menos repetitivas sin perder fidelidad.

## Medición

En el equipo de desarrollo (Core i3-1115G4, solo CPU, ~2.4 GB de RAM libre):

| Prueba | Resultado |
|---|---|
| Carga de Qwen3-4B Q4_K_M | 3.9 s |
| Preguntas de repaso de una fábula (299 tokens de entrada, 261 de salida, contexto 4096) | 56.6 s, JSON válido a la primera, 4 preguntas con minutos de la transcripción |
| Clase real de 12 min, transcribir y luego resumir (`StudyAiRealIT`, contexto 6144) | Sin resultado: el sistema detuvo la prueba por falta de memoria |

Con ~5 tokens/s de salida en este i3, una clase de 1 h (6 bloques + resumen + preguntas, ~3 000 tokens de salida) tardaría del orden de 10–15 min: **no cumple aquí la meta de ≤ 2 min**, que es para la gráfica del equipo de referencia. Falta medirla allí con `StudyAiRealIT` y una clase de 1 h.

## Alternativas consideradas

- **Phi-4-mini-instruct (MIT, 3.8B):** candidato válido por licencia y tamaño. No se comparó en esta fase; queda como plan B si Qwen3 no pasa la evaluación a mano.
- **Llama 3.2 3B:** su licencia no es Apache-2.0 ni MIT (ADR-009).
- **Una sola llamada con toda la transcripción:** no cabe en 8192 tokens para clases de más de ~20 min, y el modelo pierde detalle del final.
- **Generar preguntas desde la transcripción:** más tokens de entrada; desde el resumen salen más centradas en lo importante.

## Consecuencias

- Los prompts tienen versión en el nombre; la versión se guarda en `summary.prompt_version` para poder regenerar cuando mejoren.
- El contrato `done` de IPC ahora trae `prompt_tokens` y `ms` para medir.
- Falta la evaluación a mano de 10 clases reales (§13) y la medición en la gráfica del equipo de referencia.

## Actualización 1.2.2: avance visible

En un equipo sin tarjeta gráfica, un paso del resumen puede tardar minutos sin que la barra se mueva, y parecía trabado.

- El motor `voxnote-llm` emite `progress` (fracción del texto leído, cada lote de 512 tokens) y un `token` por cada pieza que escribe (contrato `generate`; ya existían en el catálogo de eventos). Una pieza que corta un carácter UTF-8 a la mitad se guarda hasta completarlo.
- `GenerationMeter` convierte esos eventos en el avance dentro del paso (30 % leer, 70 % escribir, contra la mitad del máximo de tokens; nunca llega a 1 antes de terminar) y en un texto para el usuario en palabras, no en tokens. `JsonTextTail` sigue el JSON a medio escribir y deja solo el texto de los valores, para mostrar las últimas palabras.
- La pantalla muestra el tiempo transcurrido (se actualiza cada segundo) y, tras 20 s sin eventos, que sigue trabajando. Las actualizaciones al estado se limitan a 4 por segundo.
- Medido con Qwen3-4B en el i3 de pruebas (solo procesador): 721 tokens de entrada, 2 eventos de lectura, primer token a los 24 s, 135 tokens en 56 s; la pausa más larga entre dos eventos fue de 7.5 s.
