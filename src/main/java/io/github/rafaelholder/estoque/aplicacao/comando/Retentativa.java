package io.github.rafaelholder.estoque.aplicacao.comando;

import java.sql.SQLException;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Repete a transação inteira quando o Postgres a aborta por deadlock (40P01) ou falha de
 * serialização (40001). Só esses dois estados: são transitórios e a transação já foi desfeita,
 * então repetir é seguro. Qualquer outro erro sobe na hora.
 */
public final class Retentativa {

  static final Set<String> ESTADOS_TRANSITORIOS = Set.of("40001", "40P01");

  private final int maximoTentativas;

  public Retentativa(int maximoTentativas) {
    if (maximoTentativas < 1) {
      throw new IllegalArgumentException("maximoTentativas < 1");
    }
    this.maximoTentativas = maximoTentativas;
  }

  public <T> T executar(Supplier<T> acao) {
    for (int tentativa = 1; ; tentativa++) {
      try {
        return acao.get();
      } catch (RuntimeException e) {
        if (tentativa >= maximoTentativas || !transitoria(e)) {
          throw e;
        }
        pausar(tentativa);
      }
    }
  }

  public static boolean transitoria(Throwable erro) {
    String estado = sqlState(erro);
    return estado != null && ESTADOS_TRANSITORIOS.contains(estado);
  }

  public static String sqlState(Throwable erro) {
    for (Throwable t = erro; t != null; t = t.getCause()) {
      if (t instanceof SQLException sql && sql.getSQLState() != null) {
        return sql.getSQLState();
      }
    }
    return null;
  }

  private static void pausar(int tentativa) {
    long base = 20L * tentativa;
    try {
      Thread.sleep(base + ThreadLocalRandom.current().nextLong(base));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrompido durante a retentativa", e);
    }
  }
}
