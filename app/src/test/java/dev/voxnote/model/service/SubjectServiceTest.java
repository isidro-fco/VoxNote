package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import java.time.Clock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class SubjectServiceTest {

  private final Database db = Database.inMemory(Clock.systemUTC());
  private final SubjectService service = new SubjectService(new SqliteSubjectRepository(db));

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void newSubjectsTakeUnusedPaletteColours() {
    Subject a = service.create("  Cálculo   diferencial ");
    Subject b = service.create("Bases de datos");
    assertThat(a.name()).isEqualTo("Cálculo diferencial");
    assertThat(a.color()).isEqualTo(Subject.PALETTE.get(0));
    assertThat(b.color()).isEqualTo(Subject.PALETTE.get(1));
  }

  @Test
  void namesAreRequiredAndUniqueIgnoringCase() {
    service.create("Física");
    assertThatThrownBy(() -> service.create("física")).hasMessageContaining("Ya tienes");
    assertThatThrownBy(() -> service.create("   ")).hasMessageContaining("Escribe");
    assertThat(service.findOrCreate("FÍSICA").name()).isEqualTo("Física");
    assertThat(service.list()).hasSize(1);
  }

  @Test
  void renameRecolorAndDelete() {
    Subject s = service.create("Historia");
    service.rename(s.id(), "Historia de México");
    service.recolor(s.id(), Subject.PALETTE.get(3).toLowerCase(java.util.Locale.ROOT));
    assertThatThrownBy(() -> service.recolor(s.id(), "#123456")).hasMessageContaining("paleta");
    Subject updated = service.list().getFirst();
    assertThat(updated.name()).isEqualTo("Historia de México");
    assertThat(updated.color()).isEqualTo(Subject.PALETTE.get(3));
    service.delete(s.id());
    assertThat(service.list()).isEmpty();
  }
}
