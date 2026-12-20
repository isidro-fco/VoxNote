# Benchmark de transcripción (`tools/bench`)

Mide cada modelo instalado en cada dispositivo (ROADMAP §11.3): **RTF** (tiempo de cómputo entre duración del audio), tiempo de carga, pico de memoria y **WER** contra los fixtures. Habla con `voxnote-asr` por el mismo protocolo JSON Lines que la app, así que mide lo mismo que verá el usuario.

Solo usa la biblioteca estándar de Python 3.10+.

## Uso

```bash
python3 tools/fixtures/fetch.py                     # fixtures con referencia en tools/fixtures/cache
python3 tools/bench/bench.py                        # todos los modelos instalados, todos los dispositivos
python3 tools/bench/bench.py --models whisper-small-q5_1 --devices VULKAN,CPU --threads auto,4 --vad both --beam 1,5
python3 tools/bench/bench.py --long /ruta/clase-1h-16k.wav   # RTF sobre una clase real de 1 h
python3 tools/bench/bench.py --self-test            # prueba del cálculo de WER
```

- Los modelos se toman de la carpeta de datos de VoxNote (`--data` o `VOXNOTE_DATA` para otra). Se instalan desde Configuración.
- El motor se busca en `engines/build/<preset>/asr/` (primero los presets Vulkan); `--engine` elige otro.
- Para un audio largo, conviértelo antes: `ffmpeg -i clase.mp4 -ac 1 -ar 16000 -c:a pcm_s16le clase-16k.wav`.
- El informe queda en `build/bench/bench-<fecha>.md` (y `.json`). Los resultados que justifican una decisión se copian a `docs/bench/` y se citan en un ADR.

## Cómo leer el resultado

| Columna | Significado |
|---|---|
| RTF fixtures | Cómputo / duración sobre los fixtures. 0.17 = 1 h en 10 min |
| RTF largo | Igual, sobre `--long` (lo que cuenta para la meta de 1 h) |
| WER | Errores de palabra contra la referencia, con las reglas de `Wer.java` |
| Memoria | Pico de RAM del proceso (`VmHWM`, solo Linux) |

Las metas de §11.3 son para el **equipo de referencia** (Core Ultra 5 225H, Arc 130T): Balanceada en gráfica RTF ≤ 0.17, Máxima en gráfica ≤ 20 min por hora, WER Balanceada ≤ 15 %.
