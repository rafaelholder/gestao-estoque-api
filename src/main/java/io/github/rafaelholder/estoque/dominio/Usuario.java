package io.github.rafaelholder.estoque.dominio;

import java.util.Objects;
import java.util.Set;

/**
 * Quem está agindo. O id é o "sub" do token (opaco, sem dado pessoal); nunca o nome ou o e-mail.
 */
public record Usuario(String id, Set<Papel> papeis) {

  public Usuario {
    Objects.requireNonNull(id, "id");
    papeis = Set.copyOf(papeis);
  }

  public boolean tem(Papel papel) {
    return papeis.contains(papel);
  }
}
