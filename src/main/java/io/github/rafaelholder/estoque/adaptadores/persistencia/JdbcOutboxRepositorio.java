package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.EventoProcessadoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.OutboxPorta;
import io.github.rafaelholder.estoque.dominio.Ids;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
class JdbcOutboxRepositorio implements OutboxPorta, EventoProcessadoPorta {

  private final JdbcClient jdbc;
  private final ObjectMapper json;

  JdbcOutboxRepositorio(JdbcClient jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void registrar(String tipo, UUID agregadoId, Map<String, Object> payload) {
    jdbc.sql(
            """
            INSERT INTO outbox (id, tipo, agregado_id, payload)
            VALUES (:id, :tipo, :agregado, CAST(:payload AS jsonb))
            """)
        .param("id", Ids.novo())
        .param("tipo", tipo)
        .param("agregado", agregadoId)
        .param("payload", json.writeValueAsString(payload))
        .update();
  }

  /** SKIP LOCKED: duas instâncias publicando ao mesmo tempo pegam eventos diferentes. */
  @Override
  public List<EventoPendente> travarPendentes(int limite) {
    return jdbc.sql(
            """
            SELECT id, tipo, agregado_id, payload::text AS payload
              FROM outbox
             WHERE publicado_em IS NULL
             ORDER BY criado_em
             LIMIT :limite
             FOR UPDATE SKIP LOCKED
            """)
        .param("limite", limite)
        .query(EventoPendente.class)
        .list();
  }

  @Override
  public void marcarPublicado(UUID id) {
    jdbc.sql("UPDATE outbox SET publicado_em = now(), tentativas = tentativas + 1 WHERE id = :id")
        .param("id", id)
        .update();
  }

  @Override
  public void registrarFalha(UUID id) {
    jdbc.sql("UPDATE outbox SET tentativas = tentativas + 1 WHERE id = :id")
        .param("id", id)
        .update();
  }

  @Override
  public boolean registrarSeNovo(UUID eventoId, String consumidor) {
    return jdbc.sql(
                """
                INSERT INTO evento_processado (evento_id, consumidor) VALUES (:evento, :consumidor)
                ON CONFLICT DO NOTHING
                """)
            .param("evento", eventoId)
            .param("consumidor", consumidor)
            .update()
        == 1;
  }
}
