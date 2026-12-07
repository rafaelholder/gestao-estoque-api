package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.Ajuste;
import io.github.rafaelholder.estoque.aplicacao.porta.AjustePorta;
import io.github.rafaelholder.estoque.dominio.StatusAjuste;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAjusteRepositorio implements AjustePorta {

  private final JdbcClient jdbc;

  JdbcAjusteRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void criar(Ajuste a) {
    jdbc.sql(
            """
            INSERT INTO ajuste (id, deposito_id, produto_id, lote_id, delta, motivo, status,
                                solicitante_id, aprovador_id, operacao_id, decidido_em)
            VALUES (:id, :deposito, :produto, :lote, :delta, :motivo, :status, :solicitante,
                    :aprovador, :operacao,
                    CASE WHEN :status = 'PENDENTE' THEN NULL ELSE now() END)
            """)
        .param("id", a.id())
        .param("deposito", a.depositoId())
        .param("produto", a.produtoId())
        .param("lote", a.loteId())
        .param("delta", a.delta())
        .param("motivo", a.motivo())
        .param("status", a.status().name())
        .param("solicitante", a.solicitanteId())
        .param("aprovador", a.aprovadorId())
        .param("operacao", a.operacaoId())
        .update();
  }

  @Override
  public Optional<Ajuste> travar(UUID id) {
    return jdbc.sql(
            """
            SELECT id, deposito_id, produto_id, lote_id, delta, motivo, status, solicitante_id,
                   aprovador_id, operacao_id
              FROM ajuste WHERE id = :id FOR UPDATE
            """)
        .param("id", id)
        .query(Ajuste.class)
        .optional();
  }

  @Override
  public void decidir(UUID id, StatusAjuste status, String aprovadorId, UUID operacaoId) {
    jdbc.sql(
            """
            UPDATE ajuste SET status = :status, aprovador_id = :aprovador, operacao_id = :operacao,
                              decidido_em = now()
             WHERE id = :id AND status = 'PENDENTE'
            """)
        .param("id", id)
        .param("status", status.name())
        .param("aprovador", aprovadorId)
        .param("operacao", operacaoId)
        .update();
  }
}
