package io.github.rafaelholder.estoque.dominio;

/**
 * Unidade mínima em que a quantidade é guardada. Quantidades são sempre inteiras nessa unidade (ver
 * docs/adr/0003): 1,5 kg vira 1500 G. Assim não há arredondamento.
 */
public enum UnidadeMedida {
  UN,
  G,
  ML
}
