package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.ProdutoPorta;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class ProdutoAtivo {

  private final ProdutoPorta produtos;

  ProdutoAtivo(ProdutoPorta produtos) {
    this.produtos = produtos;
  }

  Produto exigir(UUID produtoId) {
    Produto produto =
        produtos
            .buscar(produtoId)
            .orElseThrow(() -> new RecursoNaoEncontradoException("Produto", produtoId));
    if (!produto.ativo()) {
      throw new RegraDeNegocioException(
          Violacao.PRODUTO_INATIVO, "Produto %s está inativo".formatted(produto.sku()));
    }
    return produto;
  }
}
