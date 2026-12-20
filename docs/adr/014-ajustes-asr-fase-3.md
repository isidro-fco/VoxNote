# ADR-014: Ajustes de transcripción tras el benchmark de la Fase 3

- **Estado:** Aceptada (provisional hasta medir en el equipo de referencia)
- **Fecha:** 2026-12-20

## Contexto

La Fase 3 pide medir RTF y WER por modelo y dispositivo con `tools/bench` y ajustar hilos, cuantización y VAD con esos datos (ROADMAP §11.3, §13). Las metas de velocidad (§11.3) son para la **gráfica del equipo de referencia** (Core Ultra 5 225H, Arc 130T).

La medición se hizo en el equipo de desarrollo: Core i3-1115G4 (2 núcleos, 4 hilos), solo CPU, porque ahí no hay herramientas para compilar Vulkan. Fixtures: 3 fábulas leídas en español, 130 s. Datos completos en [`docs/bench/2026-12-20-i3-1115g4-cpu.md`](../bench/2026-12-20-i3-1115g4-cpu.md).

| Nivel | Modelo | RTF CPU (beam 1, VAD) | RTF CPU (beam 5, VAD) | WER (beam 1, VAD) | Memoria |
|---|---|---|---|---|---|
| Rápida | base q5_1 | 0.076 | 0.147 | 13.7 % | ~210 MB |
| Balanceada | small q5_1 | 0.332 | 0.453 | 7.4 % | ~410 MB |
| Máxima | large-v3-turbo q5_0 | 1.486 | 1.584 | 2.9 % | ~800 MB |

## Decisión

1. **Búsqueda voraz (beam 1) por defecto en los tres niveles.** El beam 5 cuesta de 7 % (turbo) a 93 % (base) más tiempo. No mejora el WER en small ni en turbo; en base lo mejora solo 1 punto, y Rápida existe para ser rápida. El contrato conserva `beam_size` (por defecto 5 en el motor), así que se puede volver a subir sin cambiar el protocolo.
2. **VAD (Silero v6.2.0) activado siempre que esté instalado.** Ahorra de 5 % a 19 % del tiempo. Su efecto en el WER es pequeño y en ambos sentidos: mejora turbo (3.4 → 2.9 %) y small con beam 5 (8.3 → 7.8 %), y empeora un poco small con beam 1 (6.9 → 7.4 %) y base (10.8 → 12.7 %). Con 130 s de audio, cada punto son 2 o 3 palabras. En clases reales, con silencios largos, el ahorro será mayor y el VAD también evita que whisper invente texto en los silencios.
3. **Hilos: se mantiene `min(6, P + E/2)`** (§8.1). En el i3 la regla da 2 hilos (núcleos físicos) y rinde igual que 4 hilos con SMT; la diferencia entre corridas es ruido. En el Ultra 5 225H da 6.
4. **Cuantización sin cambios:** q5_1 para base y small, q5_0 para large-v3-turbo. Con beam 1 y VAD, Balanceada ya cumple la meta de WER (7.4 % ≤ 15 %) con ~410 MB de RAM, lejos del presupuesto de §11.1.

## Metas de §11.3

| Meta | Resultado | Estado |
|---|---|---|
| WER Balanceada ≤ 15 % | 7.4 % (CPU; el dispositivo no cambia el texto) | ✓ en estos fixtures |
| Balanceada en gráfica RTF ≤ 0.17 | Sin medir: falta el equipo de referencia | Pendiente |
| Máxima en gráfica ≤ 20 min por hora | Sin medir: falta el equipo de referencia | Pendiente |

Como referencia, Balanceada **solo en CPU** en un i3 de 2 núcleos transcribe 1 h en unos 20 min (RTF 0.33). La gráfica Arc 130T debería quedar varias veces por debajo de eso, pero no se da por cumplido sin medirlo.

## Consecuencias

- `ModelService.BEAM_SIZE = 1`. El VAD se descarga junto con el primer nivel.
- Para cerrar las metas de velocidad hay que correr en el equipo de referencia, con el preset `windows-vulkan-release`: `python3 tools/bench/bench.py --devices VULKAN,CPU --long clase-1h-16k.wav`. Esos resultados se agregan a `docs/bench/` y actualizan esta ADR. Si alguna meta no se cumple, se ajusta el modelo o la cuantización por nivel.
- Los fixtures actuales son lectura clara. Hay que repetir la decisión del beam con grabaciones reales de clase (ruido, eco, varias voces), donde el beam suele ayudar más.
