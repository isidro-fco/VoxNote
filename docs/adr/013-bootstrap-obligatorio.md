# ADR-013: Bootstrap obligatorio: BootstrapFX + cuadrícula propia de 12 columnas

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

Se quiere el vocabulario y la disciplina responsiva de Bootstrap, pero Bootstrap 5 es CSS para HTML y JavaFX no puede leerlo.

## Decisión

Se usa BootstrapFX 0.4.0 (clases `btn`, `panel`, `alert`, `badge`…) con un tema propio encima, y una cuadrícula propia en `dev.voxnote.view.layout` (`Breakpoint`, `Responsive`, `BsContainer`, `BsRow`, `BsCol`, `BsVisibility`) con los breakpoints de Bootstrap 5. Prohibido Bootstrap web dentro de un `WebView`.

## Alternativas consideradas

- **Bootstrap 5 en un WebView:** Duplicaría la RAM de la interfaz y rompería el principio de app ligera.
- **Solo GridPane / HBox:** Sin breakpoints ni reacomodo declarativo.

## Consecuencias

- Pruebas en seis anchos (560–1600 px) en cada PR con cambios visuales.
- BootstrapFX define `* { -fx-font-family: sans-serif }`; `tokens.css` lo sobrescribe.
- Si BootstrapFX falla con JavaFX 25, su CSS (MIT) se copia a `vendor/bootstrapfx/`.
