package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AuditoriaPorta {

  void registrar(
      String usuarioId, String acao, String entidade, UUID entidadeId, Map<String, Object> detalhe);

  List<RegistroAuditoria> listar(UUID cursor, int limite);
}
