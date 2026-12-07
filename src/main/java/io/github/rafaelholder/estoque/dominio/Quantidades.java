package io.github.rafaelholder.estoque.dominio;

public final class Quantidades {

  private Quantidades() {}

  public static long exigirPositiva(long quantidade) {
    if (quantidade <= 0) {
      throw new IllegalArgumentException("Quantidade deve ser maior que zero: " + quantidade);
    }
    return quantidade;
  }
}
