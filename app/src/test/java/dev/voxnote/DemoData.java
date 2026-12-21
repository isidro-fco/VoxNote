package dev.voxnote;

import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.media.FakeAudioPlayer;
import dev.voxnote.model.media.WaveformBuilder;
import dev.voxnote.model.repository.LessonRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** An in-memory app context filled with sample lessons, for UI tests and screenshots. */
final class DemoData {

  private DemoData() {}

  /** Empty database. */
  static AppContext empty() {
    try {
      return AppContext.inMemory(
          Files.createTempDirectory("voxnote-ui"),
          new FakeAudioPlayer(),
          (url, from) -> {
            throw new dev.voxnote.model.catalog.ModelException("Sin red en las pruebas");
          },
          DemoData::devices);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /** The reference machine (ROADMAP §3.1), as the engine's probe would report it. */
  static java.util.List<dev.voxnote.model.domain.ComputeDevice> devices() {
    return java.util.List.of(
        new dev.voxnote.model.domain.ComputeDevice(
            dev.voxnote.model.domain.Device.CPU, "Intel(R) Core(TM) Ultra 5 225H", null, null),
        new dev.voxnote.model.domain.ComputeDevice(
            dev.voxnote.model.domain.Device.VULKAN, "Intel(R) Arc(TM) 130T GPU", 8192L, 0));
  }

  /**
   * Fakes installed models without their weights: a file of the right size (sparse) plus the
   * verified marker is what the model manager checks. Rápida and the VAD are installed and in use;
   * Balanceada is paused at about 42 %.
   */
  static void installModels(AppContext ctx) {
    var catalog = dev.voxnote.model.catalog.ModelCatalog.bundled();
    try {
      for (var m : catalog.all()) {
        Path folder =
            ctx.paths().root().resolve("models").resolve(m.kind().folder()).resolve(m.id());
        Files.createDirectories(folder);
        boolean installed =
            m.kind() == dev.voxnote.model.domain.ModelKind.VAD
                || m.tier() == dev.voxnote.model.domain.PrecisionTier.FAST;
        boolean paused = m.tier() == dev.voxnote.model.domain.PrecisionTier.BALANCED;
        if (installed) {
          sparse(folder.resolve(m.file()), m.sizeBytes());
          Files.writeString(folder.resolve(".verified"), m.sha256() + "\n");
        } else if (paused) {
          sparse(folder.resolve(m.file() + ".part"), (long) (m.sizeBytes() * 0.42));
        }
      }
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    ctx.models().selectTier(dev.voxnote.model.domain.PrecisionTier.FAST);
  }

  /** Fakes one more installed level (see {@link #installModels}). */
  static void installTier(AppContext ctx, dev.voxnote.model.domain.PrecisionTier tier) {
    var m = dev.voxnote.model.catalog.ModelCatalog.bundled().asr(tier).orElseThrow();
    Path folder = ctx.paths().root().resolve("models").resolve(m.kind().folder()).resolve(m.id());
    try {
      Files.createDirectories(folder);
      Files.deleteIfExists(folder.resolve(m.file() + ".part"));
      sparse(folder.resolve(m.file()), m.sizeBytes());
      Files.writeString(folder.resolve(".verified"), m.sha256() + "\n");
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /** Fakes the study AI model as installed (see {@link #installModels}). */
  static void installLlm(AppContext ctx) {
    var m =
        dev.voxnote.model.catalog.ModelCatalog.bundled().all().stream()
            .filter(x -> x.kind() == dev.voxnote.model.domain.ModelKind.LLM)
            .findFirst()
            .orElseThrow();
    Path folder = ctx.paths().root().resolve("models").resolve(m.kind().folder()).resolve(m.id());
    try {
      Files.createDirectories(folder);
      sparse(folder.resolve(m.file()), m.sizeBytes());
      Files.writeString(folder.resolve(".verified"), m.sha256() + "\n");
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    ctx.models().refresh();
  }

  private static void sparse(Path file, long size) throws java.io.IOException {
    try (var raf = new java.io.RandomAccessFile(file.toFile(), "rw")) {
      raf.setLength(size);
    }
  }

  /** Four lessons; the first one is shown in the transcript panel, still transcribing. */
  static AppContext filled() {
    AppContext ctx = empty();
    String[][] lessons = {
      {"Bases de datos", "Clase 12 · Normalización", "TRANSCRIBING"},
      {"Cálculo diferencial", "Límites y continuidad", "READY"},
      {"Física", "Tiro parabólico", "READY"},
      {"Inglés", "Present perfect", "QUEUED"},
    };
    long first = 0;
    for (String[] l : lessons) {
      Subject s = ctx.subjects().findOrCreate(l[0]);
      long id =
          ctx.lessons()
              .create(new LessonRepository.NewLesson(s.id(), l[1], "/clases/x.mp4", "es"))
              .id();
      ctx.lessons().updateAudio(id, Path.of("/media/" + id + ".m4a").toString(), "", 3_120_000);
      ctx.lessons().updateStatus(id, LessonStatus.valueOf(l[2]));
      if (first == 0) {
        first = id;
      }
    }
    List<String> text =
        List.of(
            "Bueno, hoy vamos a ver normalización, que es una de las partes que más entra en el examen.",
            "La primera forma normal pide que cada columna tenga valores atómicos: nada de listas dentro de una celda.",
            "Por ejemplo, si un alumno tiene tres teléfonos, no los ponemos separados por comas en la misma columna.");
    for (int i = 0; i < text.size(); i++) {
      ctx.segments().insert(Segment.of(first, i, i * 14_000L, (i + 1) * 14_000L, text.get(i)));
    }
    long ready =
        ctx.lessons().findRecent(10).stream()
            .filter(l -> l.title().equals("Límites y continuidad"))
            .findFirst()
            .orElseThrow()
            .id();
    fillReadyLesson(ctx, ready);
    ctx.home().reload();
    ctx.home().show(first);
    ctx.home().shownProgressProperty().set(0.42);
    return ctx;
  }

  /**
   * A READY English lecture imported from a link, with all but its last paragraph translated to
   * Spanish (ADR-020). Returns its id.
   */
  static long englishLesson(AppContext ctx) {
    Subject s = ctx.subjects().findOrCreate("Inglés");
    long id =
        ctx.lessons()
            .create(
                new LessonRepository.NewLesson(
                    s.id(),
                    "Lecture 3 · Present perfect",
                    null,
                    null,
                    "https://www.youtube.com/watch?v=demo",
                    "es"))
            .id();
    ctx.lessons().updateAudio(id, "/media/" + id + "/audio.m4a", "", 1_260_000);
    ctx.lessons()
        .updateTranscription(id, "whisper-small", dev.voxnote.model.domain.Device.CPU, "en");
    ctx.lessons().updateStatus(id, LessonStatus.READY);
    List<String> text =
        List.of(
            "Today we are going to talk about the present perfect and when we use it.",
            "We use it for experiences: I have visited Mexico City three times.",
            "We also use it for actions that started in the past and continue now.",
            "For homework, write five sentences about your own experiences.");
    List<String> spanish =
        List.of(
            "Hoy vamos a hablar del presente perfecto y de cuándo lo usamos.",
            "Lo usamos para experiencias: he visitado la Ciudad de México tres veces.",
            "También lo usamos para acciones que empezaron en el pasado y siguen ahora.");
    java.util.Map<Long, String> translated = new java.util.LinkedHashMap<>();
    for (int i = 0; i < text.size(); i++) {
      Segment seg =
          ctx.segments().insert(Segment.of(id, i, i * 15_000L, (i + 1) * 15_000L, text.get(i)));
      if (i < spanish.size()) {
        translated.put(seg.id(), spanish.get(i));
      }
    }
    ctx.translations().saveTexts(id, translated);
    return id;
  }

  /** Id of the READY demo lesson with transcript, bookmarks, notes and waveform. */
  static long readyLesson(AppContext ctx) {
    return ctx.lessons().findRecent(10).stream()
        .filter(l -> l.title().equals("Límites y continuidad"))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private static void fillReadyLesson(AppContext ctx, long id) {
    List<String> text =
        List.of(
            "Arrancamos con la idea intuitiva de límite: a qué valor se acerca una función cuando x se acerca a un punto.",
            "Ojo, no importa lo que valga la función en el punto, sino lo que pasa a su alrededor.",
            "Esto viene seguro en el examen: los límites laterales tienen que coincidir para que exista el límite.",
            "Por ejemplo, la función parte entera tiene límites laterales distintos en cada entero.",
            "Una función es continua en un punto si el límite existe y es igual al valor de la función.",
            "Hay tres tipos de discontinuidad: removible, de salto y esencial; vamos con ejemplos de cada una.",
            "La removible se arregla redefiniendo un solo punto; la de salto no tiene arreglo.",
            "Para la tarea: resuelvan los ejercicios del uno al doce de la sección dos punto tres.");
    List<Segment> stored = new java.util.ArrayList<>();
    for (int i = 0; i < text.size(); i++) {
      stored.add(
          ctx.segments().insert(Segment.of(id, i, i * 21_000L, (i + 1) * 21_000L, text.get(i))));
    }
    try {
      byte[] values = new byte[3_120 * 5];
      java.util.Random random = new java.util.Random(7);
      for (int i = 0; i < values.length; i++) {
        double phrase = Math.abs(Math.sin(i / 23.0)) * (0.4 + 0.6 * Math.abs(Math.cos(i / 97.0)));
        values[i] = (byte) Math.min(255, 12 + phrase * (120 + random.nextInt(120)));
      }
      Path peaks = Files.createTempDirectory("voxnote-peaks").resolve("peaks.bin");
      WaveformBuilder.write(new Peaks(5, values), peaks);
      ctx.lessons().updateAudio(id, "/media/" + id + "/audio.m4a", peaks.toString(), 3_120_000);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    ctx.lessons().updateLastPosition(id, 47_000);
    Segment exam = stored.get(2);
    ctx.bookmarks().insert(id, exam.id(), exam.startMs(), BookmarkTag.EXAM);
    Segment mark = stored.get(4);
    ctx.bookmarks().insert(id, mark.id(), mark.startMs(), BookmarkTag.MARK);
    ctx.notes().insert(id, 44_000, "Preguntar si entra la definición formal con épsilon y delta.");
    ctx.notes().insert(id, 130_000, "Hacer tabla con los 3 tipos de discontinuidad.");
    ctx.study()
        .save(
            id,
            dev.voxnote.model.study.SummaryJson.write(demoSummary()),
            "qwen3-4b-instruct-2507-q4_k_m",
            dev.voxnote.model.study.Prompts.VERSION,
            List.of(
                dev.voxnote.model.domain.QuizItem.of(
                    id,
                    "¿Qué condición deben cumplir los límites laterales para que exista el límite?",
                    "Tienen que coincidir: si son distintos, el límite no existe.",
                    42_000),
                dev.voxnote.model.domain.QuizItem.of(
                    id,
                    "¿Cuándo es continua una función en un punto?",
                    "Cuando el límite existe y es igual al valor de la función en ese punto.",
                    84_000),
                dev.voxnote.model.domain.QuizItem.of(
                    id,
                    "¿Qué tipo de discontinuidad se arregla redefiniendo un solo punto?",
                    "La removible.",
                    126_000)));
  }

  /** The summary of the ready demo lesson, as the study AI would store it. */
  static dev.voxnote.model.domain.Summary demoSummary() {
    var t =
        (java.util.function.BiFunction<String, Long, dev.voxnote.model.domain.Summary.TimedText>)
            dev.voxnote.model.domain.Summary.TimedText::new;
    return new dev.voxnote.model.domain.Summary(
        List.of(
            t.apply("El límite describe a qué valor se acerca una función cerca de un punto.", 0L),
            t.apply("Lo que vale la función en el punto no importa para el límite.", 21_000L),
            t.apply("El límite existe solo si los límites laterales coinciden.", 42_000L),
            t.apply("Una función es continua si el límite existe y es igual a su valor.", 84_000L),
            t.apply("Hay tres discontinuidades: removible, de salto y esencial.", 105_000L)),
        List.of(
            new dev.voxnote.model.domain.Summary.Term(
                "Límite lateral", "El valor al que se acerca la función por un solo lado.", 42_000),
            new dev.voxnote.model.domain.Summary.Term(
                "Discontinuidad removible", "Se arregla redefiniendo un solo punto.", 126_000)),
        List.of(t.apply("Ejercicios 1 al 12 de la sección 2.3.", 147_000L)));
  }
}
