package io.github.rafaelholder.estoque.aplicacao.porta;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface LotePorta {

  Lote obterOuCriar(UUID produtoId, String codigo, LocalDate validade);

  Optional<Lote> buscar(UUID id);
}
