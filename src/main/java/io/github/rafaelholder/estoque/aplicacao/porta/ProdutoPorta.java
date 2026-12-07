package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProdutoPorta {

  void criar(Produto produto);

  Optional<Produto> buscar(UUID id);

  /** Lock otimista: só grava se a versão no banco for a esperada. */
  boolean atualizar(Produto produto, long versaoEsperada);

  List<Produto> listar(String busca, String cursorSku, int limite);
}
