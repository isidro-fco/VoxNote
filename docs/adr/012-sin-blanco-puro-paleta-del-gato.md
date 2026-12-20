# ADR-012: Sin blanco puro en la interfaz; paleta del gato como tokens CSS

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

La identidad de VoxNote se basa en el gato atigrado de Issi; el blanco puro rompe la calidez del diseño y cansa la vista.

## Decisión

Toda superficie clara es crema (`-vx-cream`) o marfil (`-vx-ivory`). Los colores viven como *looked-up colors* en `css/tokens.css`. `StyleRulesTest` falla si aparece blanco puro en CSS o FXML.

## Alternativas consideradas

- **Tema claro estándar de Modena:** Genérico y con blancos puros.

## Consecuencias

- Los colores base de Modena (`-fx-base`, etc.) se mapean a la paleta.
- Contraste mínimo 4.5:1 en texto.
