# Diseño

La referencia aprobada es el lienzo **“VoxNote — interfaz”** (ROADMAP §10): *Logo y paleta*, *Inicio* y *Clase transcrita*.

| Carpeta | Contenido |
|---|---|
| `logo/` | Logo del gato en SVG, generado desde `CatLogo` con `./gradlew :app:exportLogos` (una sola definición para la app y los archivos) |
| `screens/` | Capturas de la app en los anchos de prueba, generadas por `ScreenshotsTest` |

**Pendiente:** exportar aquí las capturas del lienzo de diseño (`canvas/`). Mientras tanto, el logo y la pantalla de Inicio son una primera versión fiel a la descripción del ROADMAP (§10.1, §10.5) y se ajustarán al compararlos con el lienzo.

Los íconos PNG (16, 32, 48 y 256 px) se generan en `app/build/logo/` con `CatLogoTest`; el `.ico` del instalador se arma en la Fase 7.
