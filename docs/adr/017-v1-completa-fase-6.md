# ADR-017: Completar la v1 en la Fase 6 (exportadores, búsqueda, marcadores, primer arranque)

- **Estado:** Aceptada
- **Fecha:** 2026-12-20

## Contexto

La Fase 6 cierra la v1: las pantallas pendientes de §10.5, los exportadores de §9.6, la búsqueda global de §9.7, el primer arranque de §9.1 y los estados vacíos y de error. El ROADMAP (§4) proponía PDFBox para PDF y docx4j para DOCX.

## Decisión

1. **PDF con Apache PDFBox 3** (Apache-2.0). El «PDF de apuntes» lleva portada (materia, clase, fecha y duración), resumen, términos, tareas, notas, marcadores y la transcripción con minutos, en tamaño carta, con Plus Jakarta Sans y JetBrains Mono incrustadas (subconjunto). Los caracteres que la fuente no tiene, como los emoji, se omiten en lugar de romper la exportación.
2. **DOCX sin docx4j.** El documento se escribe como Office Open XML: seis partes fijas en un ZIP (`DocxExporter`). docx4j añade decenas de MB, arrastra JAXB y no es módulo de JPMS, lo que complica `jlink` en la Fase 7. Para un documento de solo texto con estilos (título, encabezado cada 5 minutos, minuto de cada párrafo) no aporta nada. La salida es determinista: la misma clase da los mismos bytes.
3. **TXT** solo con el texto, un párrafo por línea en blanco. **SRT** con cortes de hasta dos líneas de 42 caracteres; los párrafos largos se reparten en varios subtítulos y su tiempo se divide según el largo de cada uno.
4. **Escritura atómica:** se escribe a un archivo temporal en la misma carpeta y se renombra al terminar, así una falla nunca deja medio documento. El nombre sugerido es «Materia - Clase.ext», sin acentos ni caracteres prohibidos en Windows.
5. **Búsqueda global** con una sola consulta FTS5 sobre `segment_fts` y `note_fts` (`UNION ALL`), ordenada por `bm25`, con un máximo de 200 resultados. Se agrupa por clase en el orden del mejor resultado y, dentro de cada clase, por minuto. El fragmento sale de `snippet()` con marcas de control que la vista convierte en negritas, así el texto del usuario nunca se interpreta como marcado.
6. **Marcadores** con su clase, materia y párrafo en una consulta: el párrafo marcado o, si el marcador no tiene uno (los de la grabación en vivo), el que sonaba en ese minuto. El filtro «Solo examen» deja solo los de «Viene en el examen».
7. **Primer arranque** en 4 pasos: bienvenida, tu equipo (lo que detectó la sonda), modelos (Balanceada más el de resumen, con tamaño y licencia; «Instalar desde archivo» para quien no tenga internet) y la primera materia. Aparece solo si nunca se terminó y no hay clases. Las descargas siguen en segundo plano al avanzar.
8. **Estados de error:**
   - Aviso en Inicio mientras falte el modelo de voz.
   - Revisión de espacio libre antes de importar, descargar o grabar, dejando siempre 200 MB libres.
   - Mensajes que dicen qué motor falta y cómo arreglarlo.

## Pendiente

- La **prueba rápida con un audio de 10 s incluido** (§9.1, paso 5) no se implementó: haría falta un audio con licencia libre dentro del instalador. La velocidad real se mide con la primera clase.

## Consecuencias

- PDFBox entra como módulo automático (`org.apache.pdfbox`), con `fontbox`, `pdfbox-io` y `commons-logging`. Para `jlink` en la Fase 7 habrá que convertirlos en módulos o empaquetarlos aparte.
- Word muestra las fuentes que tenga instaladas: si falta Plus Jakarta Sans, usa otra sin romper el documento.
