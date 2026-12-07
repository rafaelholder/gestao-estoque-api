package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.DepositoPorta;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.Usuario;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Autorização por objeto (OWASP API1, BOLA): além do papel, o usuário precisa estar vinculado ao
 * depósito. Sem vínculo, a resposta é 404, igual à de um depósito inexistente.
 */
@Component
public class ControleDeAcesso {

  private final DepositoPorta depositos;

  public ControleDeAcesso(DepositoPorta depositos) {
    this.depositos = depositos;
  }

  public void exigir(Usuario usuario, UUID depositoId) {
    if (!depositos.usuarioTemAcesso(usuario.id(), depositoId)) {
      throw new RecursoNaoEncontradoException("Depósito", depositoId);
    }
  }
}
