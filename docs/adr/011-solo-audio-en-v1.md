# ADR-011: En la v1 se reproduce solo audio; video sincronizado al backlog

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

Reproducir video sincronizado añade complejidad (códecs, memoria) que no es central para estudiar.

## Decisión

De un video solo se extrae y reproduce el audio. La vista de video sincronizada queda en el backlog.

## Alternativas consideradas

- **Video desde la v1:** Más memoria y códecs; retrasa la v1.

## Consecuencias

- `PlaybackService` envuelve `MediaPlayer` con la copia `.m4a`.
