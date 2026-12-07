package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.List;
import java.util.UUID;

public interface MovimentacaoPorta {

  /** Grava (append-only). Estornar a mesma movimentação duas vezes viola UNIQUE(estorno_de). */
  void registrar(NovaMovimentacao movimentacao);

  List<Movimentacao> daOperacao(UUID operacaoId);

  boolean operacaoEstornada(UUID operacaoId);

  /** Paginação por cursor (keyset): itens com id menor que o cursor, do mais novo ao mais velho. */
  List<Movimentacao> listar(UUID depositoId, UUID produtoId, UUID cursor, int limite);
}
