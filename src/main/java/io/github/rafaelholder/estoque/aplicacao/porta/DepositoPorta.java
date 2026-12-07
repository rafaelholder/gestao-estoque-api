package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.List;
import java.util.UUID;

public interface DepositoPorta {

  List<Deposito> doUsuario(String usuarioId);

  boolean usuarioTemAcesso(String usuarioId, UUID depositoId);
}
