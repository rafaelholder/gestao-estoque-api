package io.github.rafaelholder.estoque.dominio;

/** Lock otimista: o recurso mudou desde que o cliente o leu. */
public class VersaoDesatualizadaException extends RuntimeException {

  public VersaoDesatualizadaException(String recurso, Object id) {
    super(
        "%s %s foi alterado por outra pessoa. Leia de novo e reaplique a mudança."
            .formatted(recurso, id));
  }
}
