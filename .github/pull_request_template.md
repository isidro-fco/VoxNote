## Qué cambia

<!-- Resumen corto. Enlaza el issue: Closes #N -->

## Fase y agente

- Fase: <!-- fase-N -->
- Agente: <!-- agente:<nombre> -->

## Comprobaciones

- [ ] Contratos primero: no hay mensajes IPC ni tablas fuera de `contracts/` o las migraciones
- [ ] `./gradlew :app:check` en verde (ArchUnit, TestFX, contratos)
- [ ] `ctest --preset <preset>` en verde si cambian los motores
- [ ] Capturas en los 6 anchos si cambia la interfaz (`app/build/screens/`)
- [ ] Textos de la interfaz en español de México, con tildes
- [ ] Sin pesos de modelos, audios privados ni secretos

## Informe de QA

<!-- Lo deja el agente qa -->
