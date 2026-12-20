# ADR-002: Motores de IA en C++ como procesos aparte, comunicados por JSON Lines

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

La inferencia (Whisper, LLM) es C++ nativo. Enlazarla dentro de la JVM con JNI haría que una falla del motor tumbe la interfaz y retendría la memoria del modelo.

## Decisión

Cada motor es un ejecutable C++ independiente. Java lo lanza como proceso hijo y le habla por stdin/stdout con un objeto JSON por línea; stderr queda para logs. Los mensajes están definidos en `contracts/ipc/` (fuente de verdad).

## Alternativas consideradas

- **JNI / Panama:** Menos latencia, pero un crash del motor mata la app y la memoria no se libera al terminar.
- **HTTP / gRPC local:** Requiere puertos, puede chocar con el firewall y añade dependencias.
- **Sockets con protocolo binario:** Más eficiente, pero más difícil de depurar y de probar con archivos.

## Consecuencias

- Si un motor falla, la interfaz sigue viva y `EngineSupervisor` lo reinicia.
- Cerrar el proceso libera toda su memoria.
- Se puede probar un motor escribiendo líneas a mano o desde archivos `.jsonl`.
- El audio nunca viaja por el canal: se pasa la ruta del WAV.
