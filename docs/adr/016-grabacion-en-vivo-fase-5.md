# ADR-016: Grabación en vivo de la Fase 5 (frases por VAD, proceso propio y NPU pendiente)

- **Estado:** Aceptada (provisional: la NPU y la batería faltan por medir en el equipo de referencia)
- **Fecha:** 2026-12-20

## Contexto

La Fase 5 pide grabar una clase con el micrófono y ver el texto con ≤ 3 s de retraso durante 30 min, marcar momentos, guardar la clase al detener (con re-transcripción opcional) y resumirla (ROADMAP §9.4, §11.2). El plan original pone la NPU con OpenVINO GenAI como motor del modo en vivo. El equipo de desarrollo (Core i3-1115G4) no tiene NPU ni OpenVINO.

## Decisión

1. **Frases por VAD en Java** (`PhraseDetector`): marcos de 30 ms; la voz es lo que pasa 10 dB arriba de un piso de ruido adaptable (mínimo −55 dBFS). Una frase empieza tras 90 ms de voz (con 300 ms previos), termina con 600 ms de silencio si ya dura ≥ 2 s, y se corta a los 15 s. Los ruidos cortos sin 0.5 s de voz se descartan.
2. **`live_chunk` con contexto de audio recortado.** Whisper procesa siempre 30 s de audio; para frases cortas el motor pone `audio_ctx` al largo real de la frase (`muestras·50/16000 + 64`, entre 256 y 1500), con beam 1, sin VAD ni contexto previo. Una frase de 6 s con small pasó de 6.3 s a 1.5 s en el i3.
3. **Frases a la medida del motor.** Después de cada frase se mide cuánto tardó el motor por segundo de audio (promedio móvil). El largo máximo de frase se ajusta para que ninguna tarde más de ~2.3 s en transcribirse (entre 6 y 15 s), y pasado el 60 % de ese máximo basta una pausa de 240 ms para cerrarla. Antes de la primera medición se supone un procesador con small (0.25).
4. **Parciales solo con motor holgado** (menos de 0.12 s por segundo de audio, p. ej. la gráfica): cada 3 s el texto de la frase en curso aparece en cursiva y se reemplaza por el definitivo al cerrarla. No se guardan. En un procesador lento se apagan, porque ocupan el motor justo cuando cierra la frase.
5. **Proceso propio.** El modo en vivo usa un segundo `voxnote-asr` (`voxnote-asr-live`) y la cola de trabajos se detiene mientras se graba (`JobQueue.hold()`): termina el trabajo en curso pero no empieza otro (§11.2). El proceso en vivo se cierra al detener.
6. **Modelo en vivo:** el nivel elegido, salvo Máxima, que en vivo se cambia por Balanceada (turbo tarda más que el habla en un procesador). Si Máxima está instalada, al detener se puede **pulir** la clase: se re-transcribe completa con Máxima y su texto reemplaza al del vivo.
7. **Nada se pierde.** El audio crudo se escribe a `media/<id>/live.pcm` (se vacía al disco cada 200 ms) y cada frase se guarda al llegar. Si la app se cierra de golpe, al abrirla `recover()` convierte ese audio en el de la clase con el texto ya guardado. Al detener: WAV → AAC para reproducir, onda, duración y, si el modelo de resumen está, se encola el resumen.
8. **NPU pendiente.** El backend OpenVINO GenAI (`STATIC_PIPELINE`, caché del blob compilado) no se implementó: sin NPU ni OpenVINO aquí no se puede compilar ni probar, y escribirlo a ciegas dejaría código que nunca se ejecutó. El protocolo ya tiene el dispositivo `NPU`; el motor responde que no está disponible y se pasa a la gráfica o al procesador.

## Medición

`LiveRealIT` en el equipo de desarrollo (Core i3-1115G4, solo procesador, whisper small q5_1): 30 min de `clase10.mp4` (lectura en español, repetida para completar la media hora) pasados al ritmo de un micrófono real.

| Dato | Primera versión (frases de hasta 15 s, parciales siempre) | Versión final (frases a la medida del motor) |
|---|---|---|
| Duración | 5 min | **30 min** |
| Retraso mediano desde el fin de la frase | 4.6 s | **2.0 s** |
| Percentil 95 | 15.8 s | 4.3 s |
| Máximo | 15.8 s | 8.2 s |
| Frases con más de 3 s | 20 de 20 | 14 de 225 (6 %) |
| Clase guardada | Sí | Sí: 30.0 min, 309 párrafos, estado lista |

Las frases lentas aparecen una vez cada 10 a 15 frases y llegan a ~4.4 s: son las que se cierran mientras el motor todavía procesa la anterior y esperan su turno. Al retraso de la tabla hay que sumarle los 0.6 s de silencio con los que el detector decide que la frase terminó.

**Meta de §13 (≤ 3 s):** se cumple en la mediana y en el 94 % de las frases en un i3 sin gráfica. En la gráfica o la NPU del equipo de referencia el motor es varias veces más rápido, así que deberían encenderse los parciales y bajar la cola; falta medirlo allí. La batería (NPU contra gráfica) solo se puede medir en ese equipo.

## Alternativas consideradas

- **Ventana deslizante fija (p. ej. 5 s cada 2 s):** corta palabras a la mitad y repite texto entre ventanas; las frases por silencio dan párrafos naturales.
- **Silero VAD en el motor:** más preciso con ruido, pero obliga a mandar todo el audio al motor. El VAD por energía basta para el aula y deja el motor sin estado.
- **Usar el mismo proceso que las transcripciones de archivo:** una clase importada larga retrasaría el texto en vivo varios minutos.
- **Máxima en vivo:** en el i3 turbo va a RTF 1.5; nunca alcanzaría al profesor.

## Consecuencias

- Mientras se graba no avanzan las transcripciones ni resúmenes en cola; siguen al detener.
- Con dos procesos de voz y un resumen después, el pico de memoria es el del modelo de voz en vivo (~0.5 GB con small) más la app; el LLM nunca corre a la vez que el vivo porque la cola está detenida.
- La medición de batería (NPU contra gráfica) y el backend NPU quedan para el equipo de referencia (Core Ultra 5 225H).
