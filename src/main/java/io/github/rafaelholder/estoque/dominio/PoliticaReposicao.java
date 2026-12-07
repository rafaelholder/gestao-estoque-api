package io.github.rafaelholder.estoque.dominio;

/**
 * RN-07: o alerta de reposição dispara quando o disponível cruza o ponto de reposição para baixo.
 * Só no cruzamento: saídas seguidas abaixo do ponto não repetem o alerta.
 */
public final class PoliticaReposicao {

  private PoliticaReposicao() {}

  public static boolean deveAlertar(long disponivelAntes, long disponivelDepois, long ponto) {
    return ponto > 0 && disponivelAntes >= ponto && disponivelDepois < ponto;
  }
}
