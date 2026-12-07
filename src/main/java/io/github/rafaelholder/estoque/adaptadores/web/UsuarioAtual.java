package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.dominio.Papel;
import io.github.rafaelholder.estoque.dominio.Usuario;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.core.MethodParameter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Converte o token autenticado em Usuario (id = "sub"; papéis = authorities ROLE_*). */
@Component
class UsuarioAtual implements HandlerMethodArgumentResolver {

  @Override
  public boolean supportsParameter(MethodParameter parametro) {
    return parametro.getParameterType().equals(Usuario.class);
  }

  @Override
  public Usuario resolveArgument(
      MethodParameter parametro,
      ModelAndViewContainer mav,
      NativeWebRequest requisicao,
      WebDataBinderFactory binder) {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    if (auth == null || !auth.isAuthenticated() || auth.getName() == null) {
      throw new AccessDeniedException("Sem usuário autenticado");
    }
    Set<Papel> papeis = EnumSet.noneOf(Papel.class);
    for (GrantedAuthority a : auth.getAuthorities()) {
      String nome = a.getAuthority();
      if (nome != null && nome.startsWith("ROLE_")) {
        for (Papel p : Papel.values()) {
          if (p.name().equals(nome.substring(5))) {
            papeis.add(p);
          }
        }
      }
    }
    return new Usuario(auth.getName(), papeis);
  }
}
