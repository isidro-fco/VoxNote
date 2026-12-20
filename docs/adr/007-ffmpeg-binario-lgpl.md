# ADR-007: FFmpeg como binario LGPL externo

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

Hay que leer MP3, M4A, MP4, MKV y más, y producir WAV de 16 kHz, una copia AAC para reproducir y los picos de la onda.

## Decisión

Se incluye `ffmpeg` compilado sin componentes GPL y se invoca como proceso desde `FfmpegService`. No se enlaza.

## Alternativas consideradas

- **JavaCV:** Mucho más pesado y mezcla licencias.
- **Decodificadores en Java:** Cobertura de formatos insuficiente.

## Consecuencias

- Se cumple la LGPL incluyendo su aviso y cómo obtener el código.
- Los errores muestran el formato detectado.
