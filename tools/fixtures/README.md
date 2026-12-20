# Fixtures de audio para medir precisión (WER)

Audios en español con licencia libre y su transcripción de referencia. Sirven para medir la tasa de error de palabras (WER) de cada modelo (ROADMAP §11.3, §14).

- `fixtures.json` lista cada fixture: de dónde sale el audio (con su SHA-256), su licencia, el tramo que se evalúa (`start_ms`–`end_ms`) y de dónde sale el texto de referencia.
- `fetch.py` descarga todo a `cache/`, que **no se sube** al repositorio: los textos de referencia tienen sus propios derechos y aquí solo se enlazan.

## Uso

```bash
python3 tools/fixtures/fetch.py                       # descarga y verifica (necesita ffmpeg)
./gradlew :app:test --tests '*FixturesWerIT' -Dvoxnote.it.fixtures=true
```

La prueba usa el `voxnote-asr` compilado y el primer modelo de `models/asr/` en la carpeta de datos de VoxNote, y deja el informe en `app/build/reports/wer.md`.

## Cómo se calcula el WER

Se normalizan ambos textos (minúsculas, sin puntuación, espacios simples; las tildes se conservan) y se cuenta el mínimo de sustituciones, borrados e inserciones de palabras entre la referencia y la transcripción, dividido entre el número de palabras de la referencia.

## Agregar fixtures

Ideal: grabaciones reales de clase con permiso del profesor y transcripción revisada a mano. Agrega la entrada a `fixtures.json` con su SHA-256; si el audio trae presentación o cierre que no está en la referencia, recórtalo con `start_ms`/`end_ms`.
