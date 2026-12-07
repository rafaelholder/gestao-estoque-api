package io.github.rafaelholder.estoque.aplicacao;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class RelogioConfig {

  /** Relógio injetável: "hoje" (RN-09) e expiração (RN-06) dependem do fuso do negócio. */
  @Bean
  Clock relogio(EstoqueProperties propriedades) {
    return Clock.system(propriedades.fusoHorario());
  }
}
