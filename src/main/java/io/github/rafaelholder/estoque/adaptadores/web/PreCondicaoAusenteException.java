package io.github.rafaelholder.estoque.adaptadores.web;

class PreCondicaoAusenteException extends RuntimeException {
  PreCondicaoAusenteException() {
    super(
        "Envie o cabeçalho If-Match com o ETag lido no GET, para não sobrescrever a alteração de outra pessoa.");
  }
}
