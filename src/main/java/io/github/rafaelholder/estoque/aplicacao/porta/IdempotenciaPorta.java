package io.github.rafaelholder.estoque.aplicacao.porta;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface IdempotenciaPorta {

  /**
   * Tenta reservar a chave. Se outra transação estiver usando a mesma chave, o banco faz esta
   * esperar o fim daquela (índice único); depois devolve falso se a chave ficou gravada.
   */
  boolean reservar(String usuarioId, String chave, String hashRequisicao);

  Optional<RegistroIdempotente> buscar(String usuarioId, String chave);

  void concluir(String usuarioId, String chave, int statusHttp, String resposta);

  int removerAnterioresA(OffsetDateTime limite);

  record RegistroIdempotente(String hashRequisicao, int statusHttp, String resposta) {}
}
