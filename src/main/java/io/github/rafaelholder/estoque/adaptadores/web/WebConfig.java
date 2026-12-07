package io.github.rafaelholder.estoque.adaptadores.web;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class WebConfig implements WebMvcConfigurer {

  private final UsuarioAtual usuarioAtual;

  WebConfig(UsuarioAtual usuarioAtual) {
    this.usuarioAtual = usuarioAtual;
  }

  @Override
  public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
    resolvers.add(usuarioAtual);
  }
}
