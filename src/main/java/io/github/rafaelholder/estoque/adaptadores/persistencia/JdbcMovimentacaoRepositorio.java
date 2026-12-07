package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.Movimentacao;
import io.github.rafaelholder.estoque.aplicacao.porta.MovimentacaoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.NovaMovimentacao;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMovimentacaoRepositorio implements MovimentacaoPorta {

  private static final String SELECT =
      """
      SELECT m.id, m.operacao_id, m.tipo, m.sinal, m.deposito_id, m.produto_id, p.sku,
             m.lote_id, l.codigo AS lote, m.quantidade, m.estorno_de, m.referencia, m.motivo,
             m.usuario_id, m.criado_em
        FROM movimentacao m
        JOIN produto p ON p.id = m.produto_id
        JOIN lote l ON l.id = m.lote_id
      """;

  private final JdbcClient jdbc;

  JdbcMovimentacaoRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void registrar(NovaMovimentacao m) {
    try {
      jdbc.sql(
              """
              INSERT INTO movimentacao (id, operacao_id, tipo, sinal, deposito_id, produto_id,
                                        lote_id, quantidade, estorno_de, referencia, motivo, usuario_id)
              VALUES (:id, :operacao, :tipo, :sinal, :deposito, :produto, :lote, :quantidade,
                      :estornoDe, :referencia, :motivo, :usuario)
              """)
          .param("id", m.id())
          .param("operacao", m.operacaoId())
          .param("tipo", m.tipo().name())
          .param("sinal", m.sinal())
          .param("deposito", m.depositoId())
          .param("produto", m.produtoId())
          .param("lote", m.loteId())
          .param("quantidade", m.quantidade())
          .param("estornoDe", m.estornoDe())
          .param("referencia", m.referencia())
          .param("motivo", m.motivo())
          .param("usuario", m.usuarioId())
          .update();
    } catch (DuplicateKeyException e) {
      // Dois estornos simultâneos da mesma operação: o UNIQUE(estorno_de) decide quem fica.
      throw new RegraDeNegocioException(Violacao.ESTORNO_JA_REALIZADO);
    }
  }

  @Override
  public List<Movimentacao> daOperacao(UUID operacaoId) {
    return jdbc.sql(SELECT + " WHERE m.operacao_id = :operacao ORDER BY m.id")
        .param("operacao", operacaoId)
        .query(Movimentacao.class)
        .list();
  }

  @Override
  public boolean operacaoEstornada(UUID operacaoId) {
    return jdbc.sql(
            """
            SELECT EXISTS (
              SELECT 1 FROM movimentacao e
                JOIN movimentacao o ON o.id = e.estorno_de
               WHERE o.operacao_id = :operacao)
            """)
        .param("operacao", operacaoId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public List<Movimentacao> listar(UUID depositoId, UUID produtoId, UUID cursor, int limite) {
    String where =
        new Filtros()
            .sempre("m.deposito_id = :deposito")
            .se(produtoId != null, "m.produto_id = :produto")
            .se(cursor != null, "m.id < :cursor")
            .where();
    var consulta =
        jdbc.sql(SELECT + where + " ORDER BY m.id DESC LIMIT :limite")
            .param("deposito", depositoId);
    if (produtoId != null) {
      consulta = consulta.param("produto", produtoId);
    }
    if (cursor != null) {
      consulta = consulta.param("cursor", cursor);
    }
    return consulta.param("limite", limite).query(Movimentacao.class).list();
  }
}
