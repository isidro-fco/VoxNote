# ADR-006: SQLite con FTS5 como única base de datos

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

Los datos son de un solo usuario, locales, y la búsqueda de texto en todas las clases es una función central.

## Decisión

Una base SQLite (`voxnote.db`) con migraciones SQL propias (`V001__init.sql`, …) y tablas FTS5 de contenido externo, con `unicode61 remove_diacritics 2` para buscar sin acentos.

## Alternativas consideradas

- **H2 / HSQLDB:** Búsqueda de texto completo menos capaz.
- **Lucene aparte:** Otro índice que sincronizar.
- **Archivos JSON:** Sin consultas ni integridad referencial.

## Consecuencias

- Un solo archivo, sin servidor.
- Triggers mantienen sincronizados `segment_fts` y `note_fts`.
