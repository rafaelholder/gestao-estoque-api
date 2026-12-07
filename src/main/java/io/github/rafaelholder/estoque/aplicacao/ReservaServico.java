package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.ItemReserva;
import io.github.rafaelholder.estoque.aplicacao.porta.MovimentacaoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.Reserva;
import io.github.rafaelholder.estoque.aplicacao.porta.ReservaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoTravado;
import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.Quantidades;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.RegraFefo;
import io.github.rafaelholder.estoque.dominio.StatusReserva;
import io.github.rafaelholder.estoque.dominio.TipoMovimentacao;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * RN-06 e RN-10: a reserva separa estoque para um pedido (sai do disponível, não da quantidade) e
 * expira sozinha. Ordem de travas: primeiro a reserva, depois os saldos (em ordem de id), igual no
 * consumo, no cancelamento e na expiração.
 */
@Service
public class ReservaServico {

  public static final String USUARIO_SISTEMA = "sistema";

  private final ReservaPorta reservas;
  private final SaldoPorta saldos;
  private final MovimentacaoPorta movimentacoes;
  private final ProdutoAtivo produtoAtivo;
  private final ControleDeAcesso acesso;
  private final AuditoriaPorta auditoria;
  private final ReposicaoServico reposicao;
  private final TransactionTemplate transacao;
  private final Clock relogio;
  private final Duration validade;

  public ReservaServico(
      ReservaPorta reservas,
      SaldoPorta saldos,
      MovimentacaoPorta movimentacoes,
      ProdutoAtivo produtoAtivo,
      ControleDeAcesso acesso,
      AuditoriaPorta auditoria,
      ReposicaoServico reposicao,
      TransactionTemplate transacao,
      Clock relogio,
      EstoqueProperties propriedades) {
    this.reservas = reservas;
    this.saldos = saldos;
    this.movimentacoes = movimentacoes;
    this.produtoAtivo = produtoAtivo;
    this.acesso = acesso;
    this.auditoria = auditoria;
    this.reposicao = reposicao;
    this.transacao = transacao;
    this.relogio = relogio;
    this.validade = propriedades.reserva().validade();
  }

  @Transactional
  public ReservaResultado reservar(
      Usuario usuario, UUID depositoId, UUID produtoId, long quantidade, String referencia) {
    Quantidades.exigirPositiva(quantidade);
    acesso.exigir(usuario, depositoId);
    Produto produto = produtoAtivo.exigir(produtoId);
    List<SaldoTravado> travados = saldos.travarDoProduto(depositoId, produtoId);
    long antes = travados.stream().mapToLong(SaldoTravado::disponivel).sum();
    List<RegraFefo.Alocacao> alocacoes =
        RegraFefo.alocar(
            travados.stream().map(SaldoTravado::comoLoteDisponivel).toList(),
            quantidade,
            LocalDate.now(relogio));
    List<ItemReserva> itens =
        alocacoes.stream()
            .map(a -> new ItemReserva(a.saldoId(), a.loteId(), a.quantidade()))
            .toList();
    for (ItemReserva item : itens) {
      if (!saldos.reservar(item.saldoId(), item.quantidade())) {
        throw new IllegalStateException("Saldo travado mudou durante a reserva");
      }
    }
    Reserva reserva =
        new Reserva(
            Ids.novo(),
            depositoId,
            produtoId,
            quantidade,
            StatusReserva.ATIVA,
            referencia,
            usuario.id(),
            OffsetDateTime.now(relogio).plus(validade));
    reservas.criar(reserva, itens);
    reposicao.avaliar(depositoId, produto, antes, antes - quantidade);
    auditoria.registrar(
        usuario.id(), "RESERVA_CRIADA", "reserva", reserva.id(), Map.of("quantidade", quantidade));
    return resultado(reserva, StatusReserva.ATIVA, itens, null);
  }

  @Transactional
  public ReservaResultado consumir(Usuario usuario, UUID reservaId) {
    Reserva reserva = travarAtiva(usuario, reservaId);
    List<ItemReserva> itens = reservas.itens(reservaId);
    saldos.travar(itens.stream().map(ItemReserva::saldoId).toList());
    UUID operacao = Ids.novo();
    for (ItemReserva item : itens) {
      saldos.consumirReserva(item.saldoId(), item.quantidade());
      movimentacoes.registrar(
          MovimentacaoServico.mov(
              operacao,
              TipoMovimentacao.SAIDA,
              -1,
              reserva.depositoId(),
              reserva.produtoId(),
              item.loteId(),
              item.quantidade(),
              null,
              "reserva:" + reservaId,
              null,
              usuario));
    }
    reservas.encerrar(reservaId, StatusReserva.CONSUMIDA);
    auditoria.registrar(
        usuario.id(),
        "RESERVA_CONSUMIDA",
        "reserva",
        reservaId,
        Map.of("operacaoId", operacao.toString()));
    return resultado(reserva, StatusReserva.CONSUMIDA, itens, operacao);
  }

  @Transactional
  public ReservaResultado cancelar(Usuario usuario, UUID reservaId) {
    Reserva reserva = travarAtiva(usuario, reservaId);
    List<ItemReserva> itens = liberar(reservaId, StatusReserva.CANCELADA);
    auditoria.registrar(usuario.id(), "RESERVA_CANCELADA", "reserva", reservaId, Map.of());
    return resultado(reserva, StatusReserva.CANCELADA, itens, null);
  }

  /**
   * Expira reservas vencidas, uma por transação. Usa FOR UPDATE SKIP LOCKED: duas instâncias da API
   * rodando o job ao mesmo tempo pegam reservas diferentes, sem fila e sem processar duas vezes.
   */
  public int expirarVencidas(int maximo) {
    int expiradas = 0;
    while (expiradas < maximo) {
      Boolean feito =
          transacao.execute(status -> {
            Optional<UUID> id = reservas.travarProximaExpirada();
            if (id.isEmpty()) {
              return false;
            }
            liberar(id.get(), StatusReserva.EXPIRADA);
            auditoria.registrar(USUARIO_SISTEMA, "RESERVA_EXPIRADA", "reserva", id.get(), Map.of());
            return true;
          });
      if (!Boolean.TRUE.equals(feito)) {
        break;
      }
      expiradas++;
    }
    return expiradas;
  }

  private List<ItemReserva> liberar(UUID reservaId, StatusReserva status) {
    List<ItemReserva> itens = reservas.itens(reservaId);
    saldos.travar(itens.stream().map(ItemReserva::saldoId).toList());
    itens.forEach(i -> saldos.liberarReserva(i.saldoId(), i.quantidade()));
    reservas.encerrar(reservaId, status);
    return itens;
  }

  private Reserva travarAtiva(Usuario usuario, UUID reservaId) {
    Reserva reserva =
        reservas
            .travar(reservaId)
            .orElseThrow(() -> new RecursoNaoEncontradoException("Reserva", reservaId));
    if (!acessoPermitido(usuario, reserva)) {
      throw new RecursoNaoEncontradoException("Reserva", reservaId);
    }
    if (reserva.status() != StatusReserva.ATIVA) {
      throw new RegraDeNegocioException(
          Violacao.RESERVA_NAO_ATIVA, "Reserva está %s".formatted(reserva.status()));
    }
    if (reserva.expiraEm().isBefore(OffsetDateTime.now(relogio))) {
      throw new RegraDeNegocioException(
          Violacao.RESERVA_NAO_ATIVA, "Reserva expirou em %s".formatted(reserva.expiraEm()));
    }
    return reserva;
  }

  private boolean acessoPermitido(Usuario usuario, Reserva reserva) {
    try {
      acesso.exigir(usuario, reserva.depositoId());
      return true;
    } catch (RecursoNaoEncontradoException e) {
      return false;
    }
  }

  private static ReservaResultado resultado(
      Reserva reserva, StatusReserva status, List<ItemReserva> itens, UUID operacao) {
    return new ReservaResultado(
        reserva.id(),
        status,
        reserva.depositoId(),
        reserva.produtoId(),
        reserva.quantidade(),
        reserva.expiraEm(),
        itens,
        operacao);
  }
}
