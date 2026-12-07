package io.github.rafaelholder.estoque.adaptadores.persistencia;

import java.util.ArrayList;
import java.util.List;

/**
 * Monta o WHERE só com os filtros presentes. O padrão "(:x IS NULL OR coluna = :x)" impede o uso de
 * índice no plano genérico que o driver JDBC adota depois de 5 execuções do mesmo comando (ver
 * docs/arquitetura.md). Cada condição é um trecho fixo do código; o valor do usuário continua indo
 * só como parâmetro, nunca concatenado.
 */
final class Filtros {

  private final List<String> condicoes = new ArrayList<>();

  Filtros sempre(String condicao) {
    condicoes.add(condicao);
    return this;
  }

  Filtros se(boolean presente, String condicao) {
    if (presente) {
      condicoes.add(condicao);
    }
    return this;
  }

  String where() {
    return condicoes.isEmpty() ? "" : " WHERE " + String.join(" AND ", condicoes);
  }
}
