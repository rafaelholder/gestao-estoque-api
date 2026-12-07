package io.github.rafaelholder.estoque.adaptadores.seguranca;

import io.github.rafaelholder.estoque.dominio.Papel;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Lê realm_access.roles e aceita só os papéis conhecidos; qualquer outro é ignorado. */
class PapeisDoKeycloak implements Converter<Jwt, Collection<GrantedAuthority>> {

  private static final Set<String> CONHECIDOS =
      Arrays.stream(Papel.values()).map(Enum::name).collect(Collectors.toUnmodifiableSet());

  @Override
  public Collection<GrantedAuthority> convert(Jwt jwt) {
    Object realm = jwt.getClaims().get("realm_access");
    if (!(realm instanceof Map<?, ?> mapa) || !(mapa.get("roles") instanceof List<?> papeis)) {
      return List.of();
    }
    return papeis.stream()
        .map(String::valueOf)
        .filter(CONHECIDOS::contains)
        .<GrantedAuthority>map(p -> new SimpleGrantedAuthority("ROLE_" + p))
        .toList();
  }
}
