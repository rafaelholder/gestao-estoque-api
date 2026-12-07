package io.github.rafaelholder.estoque.dominio;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Gera UUID versão 7 (RFC 9562): 48 bits de tempo em milissegundos seguidos de bits aleatórios.
 * Ordenado no tempo (bom para índice B-tree e paginação por cursor) e sem expor uma sequência
 * adivinhável, como um id inteiro exporia.
 */
public final class Ids {

  private static final SecureRandom ALEATORIO = new SecureRandom();

  private Ids() {}

  public static UUID novo() {
    return novo(System.currentTimeMillis());
  }

  static UUID novo(long epochMillis) {
    byte[] r = new byte[10];
    ALEATORIO.nextBytes(r);
    long msb = (epochMillis & 0xFFFF_FFFF_FFFFL) << 16;
    msb |= 0x7000L;
    msb |= ((r[0] & 0x0FL) << 8) | (r[1] & 0xFFL);
    long lsb = 0;
    for (int i = 2; i < 10; i++) {
      lsb = (lsb << 8) | (r[i] & 0xFFL);
    }
    lsb = (lsb & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
    return new UUID(msb, lsb);
  }
}
