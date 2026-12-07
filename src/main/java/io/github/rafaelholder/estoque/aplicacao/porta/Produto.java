package io.github.rafaelholder.estoque.aplicacao.porta;

import io.github.rafaelholder.estoque.dominio.UnidadeMedida;
import java.util.UUID;

public record Produto(
    UUID id,
    String sku,
    String nome,
    UnidadeMedida unidadeMedida,
    long pontoReposicao,
    boolean controlaValidade,
    boolean ativo,
    long versao) {}
