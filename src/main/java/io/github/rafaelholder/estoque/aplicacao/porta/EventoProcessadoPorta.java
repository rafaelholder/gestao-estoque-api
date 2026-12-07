package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.UUID;

/** Inbox: garante que cada evento produza efeito uma vez só por consumidor. */
public interface EventoProcessadoPorta {

  boolean registrarSeNovo(UUID eventoId, String consumidor);
}
