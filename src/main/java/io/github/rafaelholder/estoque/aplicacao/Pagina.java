package io.github.rafaelholder.estoque.aplicacao;

import java.util.List;
import java.util.function.Function;

/** Página por cursor: proximoCursor nulo significa fim da lista. */
public record Pagina<T>(List<T> itens, String proximoCursor) {

  /** Recebe limite + 1 itens: o excedente só indica que existe próxima página. */
  public static <T> Pagina<T> de(List<T> itensMaisUm, int limite, Function<T, String> cursor) {
    if (itensMaisUm.size() <= limite) {
      return new Pagina<>(List.copyOf(itensMaisUm), null);
    }
    List<T> itens = List.copyOf(itensMaisUm.subList(0, limite));
    return new Pagina<>(itens, cursor.apply(itens.getLast()));
  }
}
