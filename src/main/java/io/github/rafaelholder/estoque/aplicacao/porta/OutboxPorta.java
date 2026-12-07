package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Outbox transacional: o evento é gravado na mesma transação da mudança que o causou. */
public interface OutboxPorta {

  void registrar(String tipo, UUID agregadoId, Map<String, Object> payload);

  List<EventoPendente> travarPendentes(int limite);

  void marcarPublicado(UUID id);

  void registrarFalha(UUID id);

  record EventoPendente(UUID id, String tipo, UUID agregadoId, String payload) {}
}
