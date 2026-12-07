package io.github.rafaelholder.estoque.adaptadores.persistencia;

import io.github.rafaelholder.estoque.aplicacao.porta.ItemReserva;
import io.github.rafaelholder.estoque.aplicacao.porta.Reserva;
import io.github.rafaelholder.estoque.aplicacao.porta.ReservaPorta;
import io.github.rafaelholder.estoque.dominio.StatusReserva;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReservaRepositorio implements ReservaPorta {

  private final JdbcClient jdbc;

  JdbcReservaRepositorio(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void criar(Reserva r, List<ItemReserva> itens) {
    jdbc.sql(
            """
            INSERT INTO reserva (id, deposito_id, produto_id, quantidade, status, referencia,
                                 usuario_id, expira_em)
            VALUES (:id, :deposito, :produto, :quantidade, :status, :referencia, :usuario, :expira)
            """)
        .param("id", r.id())
        .param("deposito", r.depositoId())
        .param("produto", r.produtoId())
        .param("quantidade", r.quantidade())
        .param("status", r.status().name())
        .param("referencia", r.referencia())
        .param("usuario", r.usuarioId())
        .param("expira", r.expiraEm())
        .update();
    for (ItemReserva item : itens) {
      jdbc.sql(
              """
              INSERT INTO reserva_item (reserva_id, saldo_id, lote_id, quantidade)
              VALUES (:reserva, :saldo, :lote, :quantidade)
              """)
          .param("reserva", r.id())
          .param("saldo", item.saldoId())
          .param("lote", item.loteId())
          .param("quantidade", item.quantidade())
          .update();
    }
  }

  @Override
  public Optional<Reserva> travar(UUID id) {
    return jdbc.sql(
            """
            SELECT id, deposito_id, produto_id, quantidade, status, referencia, usuario_id, expira_em
              FROM reserva WHERE id = :id FOR UPDATE
            """)
        .param("id", id)
        .query(Reserva.class)
        .optional();
  }

  @Override
  public List<ItemReserva> itens(UUID reservaId) {
    return jdbc.sql(
            "SELECT saldo_id, lote_id, quantidade FROM reserva_item WHERE reserva_id = :id"
                + " ORDER BY saldo_id")
        .param("id", reservaId)
        .query(ItemReserva.class)
        .list();
  }

  @Override
  public void encerrar(UUID id, StatusReserva status) {
    jdbc.sql("UPDATE reserva SET status = :status, encerrada_em = now() WHERE id = :id")
        .param("id", id)
        .param("status", status.name())
        .update();
  }

  @Override
  public Optional<UUID> travarProximaExpirada() {
    return jdbc.sql(
            """
            SELECT id FROM reserva
             WHERE status = 'ATIVA' AND expira_em < now()
             ORDER BY expira_em
             LIMIT 1
             FOR UPDATE SKIP LOCKED
            """)
        .query(UUID.class)
        .optional();
  }
}
