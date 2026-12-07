package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.OutboxPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.dominio.PoliticaReposicao;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** RN-07: grava o evento de reposição no outbox, na mesma transação da baixa. */
@Component
public class ReposicaoServico {

  public static final String EVENTO = "estoque.reposicao-necessaria";

  private final OutboxPorta outbox;

  public ReposicaoServico(OutboxPorta outbox) {
    this.outbox = outbox;
  }

  public void avaliar(UUID depositoId, Produto produto, long antes, long depois) {
    if (PoliticaReposicao.deveAlertar(antes, depois, produto.pontoReposicao())) {
      outbox.registrar(
          EVENTO,
          produto.id(),
          Map.of(
              "depositoId", depositoId.toString(),
              "produtoId", produto.id().toString(),
              "sku", produto.sku(),
              "nome", produto.nome(),
              "disponivel", depois,
              "pontoReposicao", produto.pontoReposicao()));
    }
  }
}
