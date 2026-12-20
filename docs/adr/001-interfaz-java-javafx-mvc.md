# ADR-001: Interfaz en Java 25 + JavaFX 25 con patrón MVC

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

VoxNote es una app de escritorio que debe dejar el hardware libre para la IA (principio 2, “ligera”). Issi domina Java y JavaFX.

## Decisión

La interfaz se escribe en Java 25 LTS con OpenJFX 25, FXML y CSS, organizada en Model–View–Controller (ROADMAP §5). Las fronteras entre capas se verifican con ArchUnit en cada build.

## Alternativas consideradas

- **Electron / web:** Más de 500 MB de RAM solo para la interfaz; descartado por el principio de app ligera.
- **Qt (C++):** Buen rendimiento, pero el equipo no lo domina y complica el flujo de la interfaz.
- **Compose Desktop:** Atractivo, pero añade Kotlin y Skia; JavaFX ya cubre lo necesario.

## Consecuencias

- Interfaz de ~250–400 MB con `-Xmx512m`.
- `jlink` + `jpackage` producen el instalador sin JRE aparte.
- Las reglas MVC son pruebas, no convenciones (ArchUnit).
