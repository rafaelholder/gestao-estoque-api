package io.github.rafaelholder.estoque.aplicacao;

import java.util.List;
import java.util.function.Function;

/** Página por cursor: proximoCursor nulo significa fim da lista. */
public record Pagina<T>(List<T> itens, String proximoCursor) {

  /**
   * Maior página aceita em qualquer listagem. A web valida antes; aqui é defesa em profundidade.
   */
  public static final int LIMITE_MAXIMO = 200;

  /**
   * Quantos itens pedir ao banco: o limite mais um, para saber se há próxima página. Recusa limite
   * fora de 1..LIMITE_MAXIMO, então a soma nunca estoura nem vira consulta sem teto (CWE-190).
   */
  public static int maisUm(int limite) {
    if (limite < 1 || limite > LIMITE_MAXIMO) {
      throw new IllegalArgumentException(
          "limite deve estar entre 1 e " + LIMITE_MAXIMO + "; recebido " + limite);
    }
    return limite + 1;
  }

  /** Recebe limite + 1 itens: o excedente só indica que existe próxima página. */
  public static <T> Pagina<T> de(List<T> itensMaisUm, int limite, Function<T, String> cursor) {
    if (itensMaisUm.size() <= limite) {
      return new Pagina<>(List.copyOf(itensMaisUm), null);
    }
    List<T> itens = List.copyOf(itensMaisUm.subList(0, limite));
    return new Pagina<>(itens, cursor.apply(itens.getLast()));
  }
}
