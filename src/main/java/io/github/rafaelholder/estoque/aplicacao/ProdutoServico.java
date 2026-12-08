package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.ProdutoPorta;
import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.UnidadeMedida;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.github.rafaelholder.estoque.dominio.VersaoDesatualizadaException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProdutoServico {

  private final ProdutoPorta produtos;
  private final AuditoriaPorta auditoria;

  public ProdutoServico(ProdutoPorta produtos, AuditoriaPorta auditoria) {
    this.produtos = produtos;
    this.auditoria = auditoria;
  }

  @Transactional
  public Produto criar(
      Usuario usuario,
      String sku,
      String nome,
      UnidadeMedida unidade,
      long pontoReposicao,
      boolean controlaValidade) {
    Produto produto =
        new Produto(
            Ids.novo(),
            sku.trim().toUpperCase(Locale.ROOT),
            nome.trim(),
            unidade,
            pontoReposicao,
            controlaValidade,
            true,
            0);
    produtos.criar(produto);
    auditoria.registrar(
        usuario.id(), "PRODUTO_CRIADO", "produto", produto.id(), Map.of("sku", produto.sku()));
    return produto;
  }

  @Transactional(readOnly = true)
  public Produto buscar(UUID id) {
    return produtos.buscar(id).orElseThrow(() -> new RecursoNaoEncontradoException("Produto", id));
  }

  @Transactional
  public Produto atualizar(
      Usuario usuario,
      UUID id,
      long versaoEsperada,
      String nome,
      long pontoReposicao,
      boolean controlaValidade,
      boolean ativo) {
    // Versão vem do If-Match. Negativa ou no teto do long nunca existiu no banco: é versão
    // desatualizada (412), e a soma abaixo não estoura (CWE-190).
    if (versaoEsperada < 0 || versaoEsperada == Long.MAX_VALUE) {
      throw new VersaoDesatualizadaException("Produto", id);
    }
    Produto atual = buscar(id);
    Produto novo =
        new Produto(
            id,
            atual.sku(),
            nome.trim(),
            atual.unidadeMedida(),
            pontoReposicao,
            controlaValidade,
            ativo,
            Math.addExact(versaoEsperada, 1));
    if (!produtos.atualizar(novo, versaoEsperada)) {
      throw new VersaoDesatualizadaException("Produto", id);
    }
    auditoria.registrar(
        usuario.id(),
        "PRODUTO_ATUALIZADO",
        "produto",
        id,
        Map.of("versao", novo.versao(), "pontoReposicao", pontoReposicao, "ativo", ativo));
    return novo;
  }

  @Transactional(readOnly = true)
  public Pagina<Produto> listar(String busca, String cursor, int limite) {
    return Pagina.de(produtos.listar(busca, cursor, Pagina.maisUm(limite)), limite, Produto::sku);
  }
}
