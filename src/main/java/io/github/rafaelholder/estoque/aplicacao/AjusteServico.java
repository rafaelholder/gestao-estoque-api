package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.Ajuste;
import io.github.rafaelholder.estoque.aplicacao.porta.AjustePorta;
import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Lote;
import io.github.rafaelholder.estoque.aplicacao.porta.LotePorta;
import io.github.rafaelholder.estoque.aplicacao.porta.MovimentacaoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoTravado;
import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.PoliticaAjuste;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.StatusAjuste;
import io.github.rafaelholder.estoque.dominio.TipoMovimentacao;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** RN-05: ajustes de inventário com segregação de funções. */
@Service
public class AjusteServico {

  private final AjustePorta ajustes;
  private final SaldoPorta saldos;
  private final LotePorta lotes;
  private final MovimentacaoPorta movimentacoes;
  private final ProdutoAtivo produtoAtivo;
  private final ControleDeAcesso acesso;
  private final AuditoriaPorta auditoria;
  private final ReposicaoServico reposicao;
  private final int limitePercentual;

  public AjusteServico(
      AjustePorta ajustes,
      SaldoPorta saldos,
      LotePorta lotes,
      MovimentacaoPorta movimentacoes,
      ProdutoAtivo produtoAtivo,
      ControleDeAcesso acesso,
      AuditoriaPorta auditoria,
      ReposicaoServico reposicao,
      EstoqueProperties propriedades) {
    this.ajustes = ajustes;
    this.saldos = saldos;
    this.lotes = lotes;
    this.movimentacoes = movimentacoes;
    this.produtoAtivo = produtoAtivo;
    this.acesso = acesso;
    this.auditoria = auditoria;
    this.reposicao = reposicao;
    this.limitePercentual = propriedades.ajuste().limitePercentualSemAprovacao();
  }

  @Transactional
  public AjusteResultado solicitar(
      Usuario usuario, UUID depositoId, UUID produtoId, UUID loteId, long delta, String motivo) {
    if (delta == 0) {
      throw new IllegalArgumentException("delta não pode ser zero");
    }
    acesso.exigir(usuario, depositoId);
    Produto produto = produtoAtivo.exigir(produtoId);
    Lote lote =
        lotes.buscar(loteId).orElseThrow(() -> new RecursoNaoEncontradoException("Lote", loteId));
    if (!lote.produtoId().equals(produtoId)) {
      throw new RegraDeNegocioException(Violacao.LOTE_DE_OUTRO_PRODUTO);
    }
    saldos.garantirLinhas(depositoId, produtoId, List.of(loteId));
    SaldoTravado saldo = saldos.travarUm(depositoId, produtoId, loteId).orElseThrow();
    exigirCobertura(saldo, delta);
    UUID id = Ids.novo();
    if (PoliticaAjuste.exigeAprovacao(saldo.quantidade(), delta, limitePercentual)) {
      ajustes.criar(
          new Ajuste(
              id,
              depositoId,
              produtoId,
              loteId,
              delta,
              motivo,
              StatusAjuste.PENDENTE,
              usuario.id(),
              null,
              null));
      auditoria.registrar(
          usuario.id(),
          "AJUSTE_SOLICITADO",
          "ajuste",
          id,
          Map.of("delta", delta, "motivo", motivo));
      return new AjusteResultado(
          id,
          StatusAjuste.PENDENTE,
          depositoId,
          produtoId,
          loteId,
          delta,
          null,
          "Ajuste acima de %d%% do saldo do lote: aguardando aprovação de outro gestor"
              .formatted(limitePercentual));
    }
    UUID operacao = aplicar(usuario, depositoId, produto, loteId, delta, motivo);
    ajustes.criar(
        new Ajuste(
            id,
            depositoId,
            produtoId,
            loteId,
            delta,
            motivo,
            StatusAjuste.APLICADO,
            usuario.id(),
            null,
            operacao));
    auditoria.registrar(
        usuario.id(), "AJUSTE_APLICADO", "ajuste", id, Map.of("delta", delta, "motivo", motivo));
    return new AjusteResultado(
        id,
        StatusAjuste.APLICADO,
        depositoId,
        produtoId,
        loteId,
        delta,
        operacao,
        "Ajuste aplicado");
  }

  @Transactional
  public AjusteResultado decidir(Usuario usuario, UUID ajusteId, boolean aprovar) {
    Ajuste ajuste =
        ajustes
            .travar(ajusteId)
            .orElseThrow(() -> new RecursoNaoEncontradoException("Ajuste", ajusteId));
    try {
      acesso.exigir(usuario, ajuste.depositoId());
    } catch (RecursoNaoEncontradoException e) {
      throw new RecursoNaoEncontradoException("Ajuste", ajusteId);
    }
    if (ajuste.status() != StatusAjuste.PENDENTE) {
      throw new RegraDeNegocioException(
          Violacao.AJUSTE_NAO_PENDENTE, "Ajuste já está %s".formatted(ajuste.status()));
    }
    PoliticaAjuste.validarAprovador(ajuste.solicitanteId(), usuario);
    if (!aprovar) {
      ajustes.decidir(ajusteId, StatusAjuste.REJEITADO, usuario.id(), null);
      auditoria.registrar(usuario.id(), "AJUSTE_REJEITADO", "ajuste", ajusteId, Map.of());
      return resultado(ajuste, StatusAjuste.REJEITADO, null, "Ajuste rejeitado");
    }
    Produto produto = produtoAtivo.exigir(ajuste.produtoId());
    SaldoTravado saldo =
        saldos.travarUm(ajuste.depositoId(), ajuste.produtoId(), ajuste.loteId()).orElseThrow();
    exigirCobertura(saldo, ajuste.delta());
    UUID operacao =
        aplicar(
            usuario,
            ajuste.depositoId(),
            produto,
            ajuste.loteId(),
            ajuste.delta(),
            ajuste.motivo());
    ajustes.decidir(ajusteId, StatusAjuste.APLICADO, usuario.id(), operacao);
    auditoria.registrar(
        usuario.id(),
        "AJUSTE_APROVADO",
        "ajuste",
        ajusteId,
        Map.of("operacaoId", operacao.toString()));
    return resultado(ajuste, StatusAjuste.APLICADO, operacao, "Ajuste aprovado e aplicado");
  }

  private static void exigirCobertura(SaldoTravado saldo, long delta) {
    if (delta < 0 && -delta > saldo.disponivel()) {
      throw new RegraDeNegocioException(
          Violacao.SALDO_INSUFICIENTE,
          "Ajuste de %d excede o disponível do lote (%d)".formatted(delta, saldo.disponivel()));
    }
  }

  private UUID aplicar(
      Usuario usuario, UUID depositoId, Produto produto, UUID loteId, long delta, String motivo) {
    long antes = saldos.disponivelTotal(depositoId, produto.id());
    UUID saldoId = saldos.ids(depositoId, produto.id(), List.of(loteId)).getFirst();
    if (delta > 0) {
      saldos.creditar(depositoId, produto.id(), loteId, delta);
    } else if (!saldos.debitar(saldoId, -delta)) {
      throw new IllegalStateException("Saldo travado mudou durante o ajuste: " + saldoId);
    }
    UUID operacao = Ids.novo();
    movimentacoes.registrar(
        MovimentacaoServico.mov(
            operacao,
            TipoMovimentacao.AJUSTE,
            delta > 0 ? +1 : -1,
            depositoId,
            produto.id(),
            loteId,
            Math.abs(delta),
            null,
            null,
            motivo,
            usuario));
    reposicao.avaliar(depositoId, produto, antes, antes + delta);
    return operacao;
  }

  private static AjusteResultado resultado(
      Ajuste ajuste, StatusAjuste status, UUID operacao, String mensagem) {
    return new AjusteResultado(
        ajuste.id(),
        status,
        ajuste.depositoId(),
        ajuste.produtoId(),
        ajuste.loteId(),
        ajuste.delta(),
        operacao,
        mensagem);
  }
}
