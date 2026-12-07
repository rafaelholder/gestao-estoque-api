package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.IdempotenciaPorta;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIdempotenciaRepositorio implements IdempotenciaPorta {

  private final JdbcClient jdbc;

  JdbcIdempotenciaRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean reservar(String usuarioId, String chave, String hashRequisicao) {
    return jdbc.sql(
                """
                INSERT INTO idempotencia (usuario_id, chave, hash_requisicao)
                VALUES (:usuario, :chave, :hash)
                ON CONFLICT (usuario_id, chave) DO NOTHING
                """)
            .param("usuario", usuarioId)
            .param("chave", chave)
            .param("hash", hashRequisicao)
            .update()
        == 1;
  }

  @Override
  public Optional<RegistroIdempotente> buscar(String usuarioId, String chave) {
    return jdbc.sql(
            """
            SELECT hash_requisicao, status_http, resposta FROM idempotencia
             WHERE usuario_id = :usuario AND chave = :chave
            """)
        .param("usuario", usuarioId)
        .param("chave", chave)
        .query(RegistroIdempotente.class)
        .optional();
  }

  @Override
  public void concluir(String usuarioId, String chave, int statusHttp, String resposta) {
    jdbc.sql(
            """
            UPDATE idempotencia SET status_http = :status, resposta = :resposta
             WHERE usuario_id = :usuario AND chave = :chave
            """)
        .param("usuario", usuarioId)
        .param("chave", chave)
        .param("status", statusHttp)
        .param("resposta", resposta)
        .update();
  }

  @Override
  public int removerAnterioresA(OffsetDateTime limite) {
    return jdbc.sql("DELETE FROM idempotencia WHERE criado_em < :limite")
        .param("limite", limite)
        .update();
  }
}
