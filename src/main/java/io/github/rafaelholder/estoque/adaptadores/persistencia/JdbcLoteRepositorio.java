package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.Lote;
import io.github.rafaelholder.estoque.aplicacao.porta.LotePorta;
import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLoteRepositorio implements LotePorta {

  private final JdbcClient jdbc;

  JdbcLoteRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Lote é somente inclusão: INSERT ... DO NOTHING e depois leitura (sem UPDATE no lote). */
  @Override
  public Lote obterOuCriar(UUID produtoId, String codigo, LocalDate validade) {
    jdbc.sql(
            """
            INSERT INTO lote (id, produto_id, codigo, validade)
            VALUES (:id, :produto, :codigo, :validade)
            ON CONFLICT ON CONSTRAINT lote_codigo_unico DO NOTHING
            """)
        .param("id", Ids.novo())
        .param("produto", produtoId)
        .param("codigo", codigo)
        .param("validade", validade)
        .update();
    Lote lote =
        jdbc.sql(
                "SELECT id, produto_id, codigo, validade FROM lote"
                    + " WHERE produto_id = :produto AND codigo = :codigo")
            .param("produto", produtoId)
            .param("codigo", codigo)
            .query(Lote.class)
            .single();
    if (!Objects.equals(lote.validade(), validade)) {
      throw new RegraDeNegocioException(
          Violacao.LOTE_VALIDADE_DIVERGENTE,
          "O lote %s já existe com validade %s".formatted(codigo, lote.validade()));
    }
    return lote;
  }

  @Override
  public Optional<Lote> buscar(UUID id) {
    return jdbc.sql("SELECT id, produto_id, codigo, validade FROM lote WHERE id = :id")
        .param("id", id)
        .query(Lote.class)
        .optional();
  }
}
