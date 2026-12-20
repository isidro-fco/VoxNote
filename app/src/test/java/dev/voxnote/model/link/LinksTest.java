package dev.voxnote.model.link;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LinksTest {

  @Test
  void acceptsWebLinksOnly() {
    assertThat(Links.normalize("  https://www.youtube.com/watch?v=abc  "))
        .contains("https://www.youtube.com/watch?v=abc");
    assertThat(Links.normalize("youtu.be/abc")).contains("https://youtu.be/abc");
    assertThat(Links.normalize("http://example.org/clase.mp3"))
        .contains("http://example.org/clase.mp3");
    assertThat(Links.normalize("file:///etc/passwd")).isEmpty();
    assertThat(Links.normalize("--exec rm")).isEmpty();
    assertThat(Links.normalize("-o /tmp/x")).isEmpty();
    assertThat(Links.normalize("hola mundo")).isEmpty();
    assertThat(Links.normalize("localhost")).isEmpty();
    assertThat(Links.normalize("")).isEmpty();
    assertThat(Links.normalize(null)).isEmpty();
  }

  @Test
  void namesTheSite() {
    assertThat(Links.site("https://www.youtube.com/watch?v=abc")).isEqualTo("youtube.com");
    assertThat(Links.site("https://youtu.be/abc")).isEqualTo("youtube.com");
    assertThat(Links.site("https://m.vimeo.com/1")).isEqualTo("vimeo.com");
  }
}
