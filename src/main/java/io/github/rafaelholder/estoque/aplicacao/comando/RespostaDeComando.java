package io.github.rafaelholder.estoque.aplicacao.comando;

/** Resposta pronta (JSON) de um comando; repetida = veio do registro de idempotência. */
public record RespostaDeComando(int status, String corpoJson, boolean repetida) {}
