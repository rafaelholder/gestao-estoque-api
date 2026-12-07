package io.github.rafaelholder.estoque.adaptadores.mensageria;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("estoque.reposicao")
record ReposicaoProperties(
    @DefaultValue("compras@estoque.local") String destino,
    @DefaultValue("estoque@estoque.local") String remetente) {}
