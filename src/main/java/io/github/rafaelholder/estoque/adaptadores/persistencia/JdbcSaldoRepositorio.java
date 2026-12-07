package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.SaldoLote;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoTravado;
import io.github.rafaelholder.estoque.dominio.Ids;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcSaldoRepositorio implements SaldoPorta {

  private static final String COLUNAS_TRAVADO =
      """
      SELECT s.id, s.deposito_id, s.lote_id, l.validade, s.quantidade, s.reservado
        FROM saldo s
        JOIN lote l ON l.id = s.lote_id
      """;

  private final JdbcClient jdbc;

  JdbcSaldoRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<SaldoTravado> travarDoProduto(UUID depositoId, UUID produtoId) {
    return jdbc.sql(
            COLUNAS_TRAVADO
                + """
                 WHERE s.deposito_id = :deposito AND s.produto_id = :produto
                 ORDER BY s.id
                 FOR UPDATE OF s
                """)
        .param("deposito", depositoId)
        .param("produto", produtoId)
        .query(SaldoTravado.class)
        .list();
  }

  @Override
  public List<SaldoTravado> travar(Collection<UUID> saldoIds) {
    if (saldoIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            COLUNAS_TRAVADO
                + """
                 WHERE s.id IN (:ids)
                 ORDER BY s.id
                 FOR UPDATE OF s
                """)
        .param("ids", List.copyOf(saldoIds))
        .query(SaldoTravado.class)
        .list();
  }

  @Override
  public void garantirLinhas(UUID depositoId, UUID produtoId, Collection<UUID> loteIds) {
    for (UUID loteId : loteIds) {
      jdbc.sql(
              """
              INSERT INTO saldo (id, deposito_id, produto_id, lote_id)
              VALUES (:id, :deposito, :produto, :lote)
              ON CONFLICT ON CONSTRAINT saldo_unico DO NOTHING
              """)
          .param("id", Ids.novo())
          .param("deposito", depositoId)
          .param("produto", produtoId)
          .param("lote", loteId)
          .update();
    }
  }

  @Override
  public List<UUID> ids(UUID depositoId, UUID produtoId, Collection<UUID> loteIds) {
    if (loteIds.isEmpty()) {
      return List.of();
    }
    return jdbc.sql(
            """
            SELECT id FROM saldo
             WHERE deposito_id = :deposito AND produto_id = :produto AND lote_id IN (:lotes)
            """)
        .param("deposito", depositoId)
        .param("produto", produtoId)
        .param("lotes", List.copyOf(loteIds))
        .query(UUID.class)
        .list();
  }

  @Override
  public UUID creditar(UUID depositoId, UUID produtoId, UUID loteId, long quantidade) {
    return jdbc.sql(
            """
            INSERT INTO saldo (id, deposito_id, produto_id, lote_id, quantidade)
            VALUES (:id, :deposito, :produto, :lote, :quantidade)
            ON CONFLICT ON CONSTRAINT saldo_unico
            DO UPDATE SET quantidade = saldo.quantidade + EXCLUDED.quantidade, atualizado_em = now()
            RETURNING id
            """)
        .param("id", Ids.novo())
        .param("deposito", depositoId)
        .param("produto", produtoId)
        .param("lote", loteId)
        .param("quantidade", quantidade)
        .query(UUID.class)
        .single();
  }

  /**
   * UPDATE condicional: a verificação e a baixa são um único comando atômico. Duas baixas
   * concorrentes não conseguem, juntas, tirar mais do que o disponível (sem "lost update").
   */
  @Override
  public boolean debitar(UUID saldoId, long quantidade) {
    return jdbc.sql(
                """
                UPDATE saldo SET quantidade = quantidade - :q, atualizado_em = now()
                 WHERE id = :id AND quantidade - reservado >= :q
                """)
            .param("id", saldoId)
            .param("q", quantidade)
            .update()
        == 1;
  }

  @Override
  public boolean reservar(UUID saldoId, long quantidade) {
    return jdbc.sql(
                """
                UPDATE saldo SET reservado = reservado + :q, atualizado_em = now()
                 WHERE id = :id AND quantidade - reservado >= :q
                """)
            .param("id", saldoId)
            .param("q", quantidade)
            .update()
        == 1;
  }

  @Override
  public void liberarReserva(UUID saldoId, long quantidade) {
    exigirUmaLinha(
        jdbc.sql(
                """
                UPDATE saldo SET reservado = reservado - :q, atualizado_em = now()
                 WHERE id = :id AND reservado >= :q
                """)
            .param("id", saldoId)
            .param("q", quantidade)
            .update(),
        saldoId);
  }

  @Override
  public void consumirReserva(UUID saldoId, long quantidade) {
    exigirUmaLinha(
        jdbc.sql(
                """
                UPDATE saldo
                   SET quantidade = quantidade - :q, reservado = reservado - :q, atualizado_em = now()
                 WHERE id = :id AND reservado >= :q
                """)
            .param("id", saldoId)
            .param("q", quantidade)
            .update(),
        saldoId);
  }

  @Override
  public long disponivelTotal(UUID depositoId, UUID produtoId) {
    return jdbc.sql(
            """
            SELECT COALESCE(SUM(quantidade - reservado), 0) FROM saldo
             WHERE deposito_id = :deposito AND produto_id = :produto
            """)
        .param("deposito", depositoId)
        .param("produto", produtoId)
        .query(Long.class)
        .single();
  }

  @Override
  public Optional<SaldoTravado> travarUm(UUID depositoId, UUID produtoId, UUID loteId) {
    return jdbc.sql(
            COLUNAS_TRAVADO
                + """
                 WHERE s.deposito_id = :deposito AND s.produto_id = :produto AND s.lote_id = :lote
                 FOR UPDATE OF s
                """)
        .param("deposito", depositoId)
        .param("produto", produtoId)
        .param("lote", loteId)
        .query(SaldoTravado.class)
        .optional();
  }

  @Override
  public List<SaldoLote> listar(UUID depositoId, UUID produtoId) {
    String where =
        new Filtros()
            .sempre("s.deposito_id = :deposito")
            .se(produtoId != null, "s.produto_id = :produto")
            .sempre("s.quantidade > 0")
            .where();
    var consulta =
        jdbc.sql(
                """
                SELECT s.id AS saldo_id, s.produto_id, p.sku, s.lote_id, l.codigo AS lote,
                       l.validade, s.quantidade, s.reservado,
                       s.quantidade - s.reservado AS disponivel
                  FROM saldo s
                  JOIN produto p ON p.id = s.produto_id
                  JOIN lote l ON l.id = s.lote_id
                """
                    + where
                    + " ORDER BY p.sku, l.validade NULLS LAST, l.codigo")
            .param("deposito", depositoId);
    if (produtoId != null) {
      consulta = consulta.param("produto", produtoId);
    }
    return consulta.query(SaldoLote.class).list();
  }

  private static void exigirUmaLinha(int linhas, UUID saldoId) {
    if (linhas != 1) {
      throw new IllegalStateException("Reserva inconsistente no saldo " + saldoId);
    }
  }
}
