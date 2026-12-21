# Cómo contribuir a VoxNote

¡Gracias por tu interés! Puedes contribuir con o sin ayuda de IA; las reglas son las mismas.

## Antes de empezar

1. Lee [`ROADMAP.md`](ROADMAP.md), sobre todo la fase en curso, y el ADR que toque tu cambio en [`docs/adr/`](docs/adr/).
2. Busca o abre un issue. Las tareas se etiquetan con `fase-N` y `agente:<nombre>`; `good first issue` marca las sencillas.
3. **Contratos primero:** si tu cambio necesita un mensaje nuevo entre la app y los motores, una salida nueva del LLM o una tabla nueva, propón primero el cambio en `contracts/` o en las migraciones.

## Flujo

1. Crea una rama `feat/<fase>-<tarea>` (o `fix/<tema>`).
2. Haz commits pequeños, uno por funcionalidad, con el formato `tipo:descripcion`:
   - `feat:importar varios archivos a la vez`
   - `fix:la onda no salta al hacer clic al final`
   - Tipos: `feat`, `fix`, `refactor`, `style`, `docs`, `test`, `build`, `ci`, `chore`, `perf`.
3. Antes de abrir el PR:
   - `./gradlew :app:spotlessApply :app:check`
   - si tocaste motores: `ctest --preset <preset>`
   - si tocaste la interfaz: revisa las capturas en `app/build/screens/` (6 anchos).
4. Abre el PR con la plantilla. `main` está protegida: Issi revisa y aprueba cada PR (squash merge).

## Estilo

- Código y comentarios en inglés; textos de la interfaz en español de México.
- Java: Google Java Format (Spotless). C++: `engines/.clang-format`.
- Respeta MVC (ROADMAP §5.1) y la cuadrícula Bootstrap (§10.8). Sin blanco puro.

## Lo que nunca se sube

Pesos de modelos, audios privados, datos personales o secretos. Los audios de prueba con licencia libre van en `tools/fixtures/`.

## Abrir el proyecto en IntelliJ IDEA

1. **File → Open** y elige la carpeta del repositorio (la que tiene `settings.gradle.kts`), no la carpeta de arriba. IntelliJ la importa como proyecto Gradle.
2. **Settings → Build, Execution, Deployment → Build Tools → Gradle:** «Gradle JVM» puede ser 21 o más nuevo. El código se compila con Java 25, que Gradle descarga solo (toolchain).
3. **File → Project Structure → SDK:** elige un JDK 25. Si no aparece, agrega el que Gradle ya bajó en `~/.gradle/jdks/` o usa «Download JDK» (Temurin 25).
4. Arriba, en la lista de configuraciones, elige **VoxNote** y pulsa ▶. Corre `./gradlew :app:run`: la app es un módulo de Java con JavaFX y flags propios, y ejecutar `VoxNoteApp.main` directo suele fallar con «JavaFX runtime components are missing». **VoxNote (pruebas)** corre `:app:check`.
