# ADR-004: whisper.cpp con Vulkan para archivos; OpenVINO GenAI para la NPU

- **Estado:** Aceptada
- **Fecha:** 2026-12-19

## Contexto

El equipo de referencia tiene una gráfica Intel Arc 130T y una NPU Intel AI Boost de 13 TOPS. Cada una rinde mejor en un tipo de trabajo (ROADMAP §3.1, §8.3).

## Decisión

Los archivos se transcriben con whisper.cpp sobre Vulkan (con respaldo a CPU). La grabación en vivo y la transcripción con batería usan `WhisperPipeline` de OpenVINO GenAI en la NPU, con `STATIC_PIPELINE` y caché del blob compilado.

## Alternativas consideradas

- **Solo CPU:** Demasiado lento para la meta de RTF ≤ 0.17 en Balanceada.
- **Solo OpenVINO:** Excelente en hardware Intel, pero Vulkan cubre también AMD y NVIDIA.
- **CUDA:** No aplica a la gráfica integrada de Intel.

## Consecuencias

- Política de dispositivos con respaldo automático (§8.3).
- OpenVINO va como componente opcional del instalador por su tamaño.
