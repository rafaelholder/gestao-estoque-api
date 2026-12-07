package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.RegistroAuditoria;
import io.github.rafaelholder.estoque.dominio.Ids;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
class JdbcAuditoriaRepositorio implements AuditoriaPorta {

  private final JdbcClient jdbc;
  private final ObjectMapper json;

  JdbcAuditoriaRepositorio(JdbcClient jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Override
  public void registrar(
      String usuarioId,
      String acao,
      String entidade,
      UUID entidadeId,
      Map<String, Object> detalhe) {
    jdbc.sql(
            """
            INSERT INTO auditoria (id, usuario_id, acao, entidade, entidade_id, detalhe, correlation_id)
            VALUES (:id, :usuario, :acao, :entidade, :entidadeId, CAST(:detalhe AS jsonb), :correlacao)
            """)
        .param("id", Ids.novo())
        .param("usuario", usuarioId)
        .param("acao", acao)
        .param("entidade", entidade)
        .param("entidadeId", entidadeId)
        .param("detalhe", json.writeValueAsString(detalhe))
        .param("correlacao", MDC.get("correlationId"))
        .update();
  }

  @Override
  public List<RegistroAuditoria> listar(UUID cursor, int limite) {
    String where = new Filtros().se(cursor != null, "id < :cursor").where();
    var consulta =
        jdbc.sql(
            """
            SELECT id, usuario_id, acao, entidade, entidade_id, detalhe::text AS detalhe,
                   correlation_id, criado_em
              FROM auditoria
            """
                + where
                + " ORDER BY id DESC LIMIT :limite");
    if (cursor != null) {
      consulta = consulta.param("cursor", cursor);
    }
    return consulta.param("limite", limite).query(RegistroAuditoria.class).list();
  }
}
