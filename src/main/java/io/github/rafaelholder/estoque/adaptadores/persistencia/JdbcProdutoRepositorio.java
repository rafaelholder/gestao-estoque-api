package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.ProdutoPorta;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProdutoRepositorio implements ProdutoPorta {

  private static final String SELECT =
      """
      SELECT id, sku, nome, unidade_medida, ponto_reposicao, controla_validade, ativo, versao
        FROM produto
      """;

  private final JdbcClient jdbc;

  JdbcProdutoRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void criar(Produto p) {
    try {
      jdbc.sql(
              """
              INSERT INTO produto (id, sku, nome, unidade_medida, ponto_reposicao, controla_validade)
              VALUES (:id, :sku, :nome, :unidade, :ponto, :controla)
              """)
          .param("id", p.id())
          .param("sku", p.sku())
          .param("nome", p.nome())
          .param("unidade", p.unidadeMedida().name())
          .param("ponto", p.pontoReposicao())
          .param("controla", p.controlaValidade())
          .update();
    } catch (DuplicateKeyException e) {
      throw new RegraDeNegocioException(
          Violacao.SKU_DUPLICADO, "Já existe um produto com o SKU %s".formatted(p.sku()));
    }
  }

  @Override
  public Optional<Produto> buscar(UUID id) {
    return jdbc.sql(SELECT + " WHERE id = :id").param("id", id).query(Produto.class).optional();
  }

  @Override
  public boolean atualizar(Produto p, long versaoEsperada) {
    return jdbc.sql(
                """
                UPDATE produto
                   SET nome = :nome, ponto_reposicao = :ponto, controla_validade = :controla,
                       ativo = :ativo, versao = versao + 1, atualizado_em = now()
                 WHERE id = :id AND versao = :versao
                """)
            .param("id", p.id())
            .param("nome", p.nome())
            .param("ponto", p.pontoReposicao())
            .param("controla", p.controlaValidade())
            .param("ativo", p.ativo())
            .param("versao", versaoEsperada)
            .update()
        == 1;
  }

  @Override
  public List<Produto> listar(String busca, String cursorSku, int limite) {
    String termo = busca == null || busca.isBlank() ? null : "%" + escaparLike(busca.trim()) + "%";
    String where =
        new Filtros()
            .se(termo != null, "(nome ILIKE :termo OR sku ILIKE :termo)")
            .se(cursorSku != null, "sku > :cursor")
            .where();
    var consulta = jdbc.sql(SELECT + where + " ORDER BY sku LIMIT :limite");
    if (termo != null) {
      consulta = consulta.param("termo", termo);
    }
    if (cursorSku != null) {
      consulta = consulta.param("cursor", cursorSku);
    }
    return consulta.param("limite", limite).query(Produto.class).list();
  }

  /** O termo do usuário entra como parâmetro; aqui só neutralizamos os curingas do LIKE. */
  static String escaparLike(String texto) {
    return texto.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
