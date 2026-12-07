package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Acesso ao saldo materializado. Regra de travas (ver docs/adr/0004): toda operação que trava mais
 * de uma linha de saldo trava em ordem crescente de id, o que elimina o ciclo que causa deadlock.
 */
public interface SaldoPorta {

  /** Trava (FOR UPDATE, em ordem de id) todas as linhas do produto no depósito. */
  List<SaldoTravado> travarDoProduto(UUID depositoId, UUID produtoId);

  /** Trava (FOR UPDATE, em ordem de id) as linhas informadas. */
  List<SaldoTravado> travar(Collection<UUID> saldoIds);

  /** Cria, se faltarem, as linhas de saldo zeradas para os lotes (sem travar as existentes). */
  void garantirLinhas(UUID depositoId, UUID produtoId, Collection<UUID> loteIds);

  List<UUID> ids(UUID depositoId, UUID produtoId, Collection<UUID> loteIds);

  /** Soma ao saldo (cria a linha se preciso). Devolve o id do saldo. */
  UUID creditar(UUID depositoId, UUID produtoId, UUID loteId, long quantidade);

  /** Tira do disponível. Falso se o disponível não cobre (UPDATE condicional, atômico). */
  boolean debitar(UUID saldoId, long quantidade);

  /** Move do disponível para o reservado. Falso se o disponível não cobre. */
  boolean reservar(UUID saldoId, long quantidade);

  void liberarReserva(UUID saldoId, long quantidade);

  /** Baixa quantidade já reservada (quantidade e reservado diminuem juntos). */
  void consumirReserva(UUID saldoId, long quantidade);

  long disponivelTotal(UUID depositoId, UUID produtoId);

  Optional<SaldoTravado> travarUm(UUID depositoId, UUID produtoId, UUID loteId);

  List<SaldoLote> listar(UUID depositoId, UUID produtoId);
}
