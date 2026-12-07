package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.StatusReserva;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReservaPorta {

  void criar(Reserva reserva, List<ItemReserva> itens);

  /** Trava a reserva (FOR UPDATE) e devolve com os itens. */
  Optional<Reserva> travar(UUID id);

  List<ItemReserva> itens(UUID reservaId);

  void encerrar(UUID id, StatusReserva status);

  /** Trava a próxima reserva ativa já vencida, pulando as que outra transação já travou. */
  Optional<UUID> travarProximaExpirada();
}
