package io.github.rafaelholder.estoque.aplicacao.porta;

import java.util.UUID;

public record Deposito(UUID id, String codigo, String nome) {}
