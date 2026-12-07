package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.StatusAjuste;
import java.util.Optional;
import java.util.UUID;

public interface AjustePorta {

  void criar(Ajuste ajuste);

  Optional<Ajuste> travar(UUID id);

  void decidir(UUID id, StatusAjuste status, String aprovadorId, UUID operacaoId);
}
