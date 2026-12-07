package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.Deposito;
import io.github.rafaelholder.estoque.aplicacao.porta.DepositoPorta;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDepositoRepositorio implements DepositoPorta {

  private final JdbcClient jdbc;

  JdbcDepositoRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public List<Deposito> doUsuario(String usuarioId) {
    return jdbc.sql(
            """
            SELECT d.id, d.codigo, d.nome
              FROM deposito d
              JOIN usuario_deposito ud ON ud.deposito_id = d.id
             WHERE ud.usuario_id = :usuario AND d.ativo
             ORDER BY d.codigo
            """)
        .param("usuario", usuarioId)
        .query(Deposito.class)
        .list();
  }

  @Override
  public boolean usuarioTemAcesso(String usuarioId, UUID depositoId) {
    return jdbc.sql(
            """
            SELECT EXISTS (
              SELECT 1 FROM usuario_deposito ud
                JOIN deposito d ON d.id = ud.deposito_id
               WHERE ud.usuario_id = :usuario AND ud.deposito_id = :deposito AND d.ativo)
            """)
        .param("usuario", usuarioId)
        .param("deposito", depositoId)
        .query(Boolean.class)
        .single();
  }
}
