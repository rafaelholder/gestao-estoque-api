package io.github.rafaelholder.estoque.dominio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdsTest {

  @Test
  void geraUuidVersao7VarianteRfc() {
    UUID id = Ids.novo();
    assertThat(id.version()).isEqualTo(7);
    assertThat(id.variant()).isEqualTo(2);
  }

  @Test
  void prefixoCresceComOTempo() {
    String antes = Ids.novo(1_000_000L).toString().substring(0, 13);
    String depois = Ids.novo(2_000_000L).toString().substring(0, 13);
    assertThat(antes).isLessThan(depois);
  }

  @Test
  void naoRepete() {
    Set<UUID> ids = new HashSet<>();
    for (int i = 0; i < 10_000; i++) {
      ids.add(Ids.novo());
    }
    assertThat(ids).hasSize(10_000);
  }
}
