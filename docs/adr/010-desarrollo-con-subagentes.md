# ADR-010: Desarrollo con subagentes de Claude Code, carpetas por agente e Issi como aprobador

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

El proyecto se construye con un equipo de agentes que pueden pisarse si editan lo mismo.

## Decisión

Diez subagentes definidos en `.claude/agents/`, cada uno con carpetas propias (ROADMAP §12.2). Un agente líder reparte tareas; `qa` y `revisor-ux` pueden bloquear un PR; Issi aprueba cada PR a `main`.

## Alternativas consideradas

- **Un solo agente generalista:** Más simple, pero sin revisiones cruzadas ni límites claros.

## Consecuencias

- Contratos primero: el `arquitecto` define `contracts/` antes de implementar.
- Commits `tipo:descripcion`, sin coautores.
