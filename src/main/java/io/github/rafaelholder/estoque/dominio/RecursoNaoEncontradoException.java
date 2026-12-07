package io.github.rafaelholder.estoque.dominio;

/**
 * Recurso inexistente ou fora do alcance do usuário. As duas situações dão a mesma resposta de
 * propósito: responder "existe, mas você não pode ver" vazaria a existência do recurso (OWASP
 * API1).
 */
public class RecursoNaoEncontradoException extends RuntimeException {

  public RecursoNaoEncontradoException(String recurso, Object id) {
    super("%s %s não encontrado".formatted(recurso, id));
  }
}
