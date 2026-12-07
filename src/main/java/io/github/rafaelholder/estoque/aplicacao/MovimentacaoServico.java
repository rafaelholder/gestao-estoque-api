package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Lote;
import io.github.rafaelholder.estoque.aplicacao.porta.LotePorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Movimentacao;
import io.github.rafaelholder.estoque.aplicacao.porta.MovimentacaoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.NovaMovimentacao;
import io.github.rafaelholder.estoque.aplicacao.porta.Produto;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoLote;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoTravado;
import io.github.rafaelholder.estoque.dominio.Ids;
import io.github.rafaelholder.estoque.dominio.Quantidades;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.RegraDeNegocioException;
import io.github.rafaelholder.estoque.dominio.RegraFefo;
import io.github.rafaelholder.estoque.dominio.TipoMovimentacao;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.github.rafaelholder.estoque.dominio.Violacao;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Entradas, saídas, transferências e estornos. Cada operação é uma transação curta. */
@Service
public class MovimentacaoServico {

  private final SaldoPorta saldos;
  private final MovimentacaoPorta movimentacoes;
  private final LotePorta lotes;
  private final ProdutoAtivo produtoAtivo;
  private final ControleDeAcesso acesso;
  private final AuditoriaPorta auditoria;
  private final ReposicaoServico reposicao;
  private final Clock relogio;

  public MovimentacaoServico(
      SaldoPorta saldos,
      MovimentacaoPorta movimentacoes,
      LotePorta lotes,
      ProdutoAtivo produtoAtivo,
      ControleDeAcesso acesso,
      AuditoriaPorta auditoria,
      ReposicaoServico reposicao,
      Clock relogio) {
    this.saldos = saldos;
    this.movimentacoes = movimentacoes;
    this.lotes = lotes;
    this.produtoAtivo = produtoAtivo;
    this.acesso = acesso;
    this.auditoria = auditoria;
    this.reposicao = reposicao;
    this.relogio = relogio;
  }

  @Transactional
  public OperacaoResultado registrarEntrada(
      Usuario usuario,
      UUID depositoId,
      UUID produtoId,
      String loteCodigo,
      LocalDate validade,
      long quantidade,
      String referencia) {
    Quantidades.exigirPositiva(quantidade);
    acesso.exigir(usuario, depositoId);
    Produto produto = produtoAtivo.exigir(produtoId);
    if (produto.controlaValidade() && validade == null) {
      throw new RegraDeNegocioException(Violacao.VALIDADE_OBRIGATORIA);
    }
    Lote lote = lotes.obterOuCriar(produtoId, loteCodigo, validade);
    UUID operacao = Ids.novo();
    saldos.creditar(depositoId, produtoId, lote.id(), quantidade);
    movimentacoes.registrar(
        mov(
            operacao,
            TipoMovimentacao.ENTRADA,
            +1,
            depositoId,
            produtoId,
            lote.id(),
            quantidade,
            null,
            referencia,
            null,
            usuario));
    auditar(usuario, "ENTRADA_REGISTRADA", operacao, depositoId, produtoId, quantidade);
    return new OperacaoResultado(operacao, movimentacoes.daOperacao(operacao));
  }

  @Transactional
  public OperacaoResultado registrarSaida(
      Usuario usuario, UUID depositoId, UUID produtoId, long quantidade, String referencia) {
    Quantidades.exigirPositiva(quantidade);
    acesso.exigir(usuario, depositoId);
    Produto produto = produtoAtivo.exigir(produtoId);
    List<SaldoTravado> travados = saldos.travarDoProduto(depositoId, produtoId);
    long antes = travados.stream().mapToLong(SaldoTravado::disponivel).sum();
    List<RegraFefo.Alocacao> alocacoes =
        RegraFefo.alocar(
            travados.stream().map(SaldoTravado::comoLoteDisponivel).toList(), quantidade, hoje());
    UUID operacao = Ids.novo();
    for (RegraFefo.Alocacao a : alocacoes) {
      debitarOuFalhar(a.saldoId(), a.quantidade());
      movimentacoes.registrar(
          mov(
              operacao,
              TipoMovimentacao.SAIDA,
              -1,
              depositoId,
              produtoId,
              a.loteId(),
              a.quantidade(),
              null,
              referencia,
              null,
              usuario));
    }
    reposicao.avaliar(depositoId, produto, antes, antes - quantidade);
    auditar(usuario, "SAIDA_REGISTRADA", operacao, depositoId, produtoId, quantidade);
    return new OperacaoResultado(operacao, movimentacoes.daOperacao(operacao));
  }

  /**
   * RN-03: a transferência é atômica (débito na origem e crédito no destino na mesma transação). As
   * linhas de origem e destino são travadas juntas, em ordem de id, para que transferências
   * cruzadas (A para B e B para A) não entrem em deadlock.
   */
  @Transactional
  public OperacaoResultado transferir(
      Usuario usuario,
      UUID origemId,
      UUID destinoId,
      UUID produtoId,
      long quantidade,
      String referencia) {
    Quantidades.exigirPositiva(quantidade);
    if (origemId.equals(destinoId)) {
      throw new RegraDeNegocioException(Violacao.TRANSFERENCIA_MESMO_DEPOSITO);
    }
    acesso.exigir(usuario, origemId);
    acesso.exigir(usuario, destinoId);
    Produto produto = produtoAtivo.exigir(produtoId);
    List<UUID> lotesCandidatos =
        saldos.listar(origemId, produtoId).stream()
            .filter(s -> s.disponivel() > 0)
            .map(SaldoLote::loteId)
            .toList();
    if (lotesCandidatos.isEmpty()) {
      throw new RegraDeNegocioException(
          Violacao.SALDO_INSUFICIENTE, "Saldo disponível 0; solicitado %d".formatted(quantidade));
    }
    saldos.garantirLinhas(destinoId, produtoId, lotesCandidatos);
    List<UUID> ids = new ArrayList<>(saldos.ids(origemId, produtoId, lotesCandidatos));
    ids.addAll(saldos.ids(destinoId, produtoId, lotesCandidatos));
    List<SaldoTravado> travados = saldos.travar(ids);
    List<RegraFefo.LoteDisponivel> naOrigem =
        travados.stream()
            .filter(t -> t.depositoId().equals(origemId))
            .map(SaldoTravado::comoLoteDisponivel)
            .toList();
    long antes = saldos.disponivelTotal(origemId, produtoId);
    List<RegraFefo.Alocacao> alocacoes = RegraFefo.alocar(naOrigem, quantidade, hoje());
    UUID operacao = Ids.novo();
    for (RegraFefo.Alocacao a : alocacoes) {
      debitarOuFalhar(a.saldoId(), a.quantidade());
      saldos.creditar(destinoId, produtoId, a.loteId(), a.quantidade());
      movimentacoes.registrar(
          mov(
              operacao,
              TipoMovimentacao.TRANSFERENCIA,
              -1,
              origemId,
              produtoId,
              a.loteId(),
              a.quantidade(),
              null,
              referencia,
              null,
              usuario));
      movimentacoes.registrar(
          mov(
              operacao,
              TipoMovimentacao.TRANSFERENCIA,
              +1,
              destinoId,
              produtoId,
              a.loteId(),
              a.quantidade(),
              null,
              referencia,
              null,
              usuario));
    }
    reposicao.avaliar(origemId, produto, antes, antes - quantidade);
    auditar(usuario, "TRANSFERENCIA_REGISTRADA", operacao, origemId, produtoId, quantidade);
    return new OperacaoResultado(operacao, movimentacoes.daOperacao(operacao));
  }

  /**
   * RN-04: movimentação não se altera nem se apaga; corrige-se com um estorno, que grava o
   * movimento inverso apontando para o original. Cada movimentação só pode ser estornada uma vez
   * (garantido também por UNIQUE no banco, o que cobre dois estornos simultâneos).
   */
  @Transactional
  public OperacaoResultado estornar(Usuario usuario, UUID operacaoId, String motivo) {
    List<Movimentacao> originais = movimentacoes.daOperacao(operacaoId);
    if (originais.isEmpty()) {
      throw new RecursoNaoEncontradoException("Operação", operacaoId);
    }
    originais.stream()
        .map(Movimentacao::depositoId)
        .distinct()
        .forEach(d -> acesso.exigir(usuario, d));
    if (originais.stream().anyMatch(m -> m.tipo() == TipoMovimentacao.ESTORNO)) {
      throw new RegraDeNegocioException(Violacao.ESTORNO_DE_ESTORNO);
    }
    if (movimentacoes.operacaoEstornada(operacaoId)) {
      throw new RegraDeNegocioException(Violacao.ESTORNO_JA_REALIZADO);
    }
    Map<Movimentacao, UUID> saldoDe = new LinkedHashMap<>();
    for (Movimentacao m : originais) {
      saldoDe.put(m, saldos.ids(m.depositoId(), m.produtoId(), List.of(m.loteId())).getFirst());
    }
    saldos.travar(saldoDe.values());
    Map<List<UUID>, Long> disponivelAntes = new LinkedHashMap<>();
    for (Movimentacao m : originais) {
      if (m.sinal() > 0) {
        disponivelAntes.computeIfAbsent(
            List.of(m.depositoId(), m.produtoId()),
            k -> saldos.disponivelTotal(k.get(0), k.get(1)));
      }
    }
    UUID operacao = Ids.novo();
    for (Movimentacao m : originais) {
      if (m.sinal() > 0) {
        if (!saldos.debitar(saldoDe.get(m), m.quantidade())) {
          throw new RegraDeNegocioException(
              Violacao.SALDO_INSUFICIENTE,
              "Não dá para estornar: o lote %s já não tem %d disponível"
                  .formatted(m.lote(), m.quantidade()));
        }
      } else {
        saldos.creditar(m.depositoId(), m.produtoId(), m.loteId(), m.quantidade());
      }
      movimentacoes.registrar(
          mov(
              operacao,
              TipoMovimentacao.ESTORNO,
              -m.sinal(),
              m.depositoId(),
              m.produtoId(),
              m.loteId(),
              m.quantidade(),
              m.id(),
              "estorno:" + operacaoId,
              motivo,
              usuario));
    }
    disponivelAntes.forEach((chave, antes) ->
        reposicao.avaliar(
            chave.get(0),
            produtoAtivo.exigir(chave.get(1)),
            antes,
            saldos.disponivelTotal(chave.get(0), chave.get(1))));
    auditoria.registrar(
        usuario.id(),
        "OPERACAO_ESTORNADA",
        "operacao",
        operacao,
        Map.of("operacaoEstornada", operacaoId.toString(), "motivo", motivo));
    return new OperacaoResultado(operacao, movimentacoes.daOperacao(operacao));
  }

  private void debitarOuFalhar(UUID saldoId, long quantidade) {
    if (!saldos.debitar(saldoId, quantidade)) {
      // A linha está travada nesta transação; chegar aqui indica defeito, não concorrência.
      throw new IllegalStateException("Saldo travado mudou durante a operação: " + saldoId);
    }
  }

  private LocalDate hoje() {
    return LocalDate.now(relogio);
  }

  private void auditar(
      Usuario usuario,
      String acao,
      UUID operacao,
      UUID depositoId,
      UUID produtoId,
      long quantidade) {
    auditoria.registrar(
        usuario.id(),
        acao,
        "operacao",
        operacao,
        Map.of(
            "depositoId",
            depositoId.toString(),
            "produtoId",
            produtoId.toString(),
            "quantidade",
            quantidade));
  }

  static NovaMovimentacao mov(
      UUID operacao,
      TipoMovimentacao tipo,
      int sinal,
      UUID depositoId,
      UUID produtoId,
      UUID loteId,
      long quantidade,
      UUID estornoDe,
      String referencia,
      String motivo,
      Usuario usuario) {
    return new NovaMovimentacao(
        Ids.novo(),
        operacao,
        tipo,
        sinal,
        depositoId,
        produtoId,
        loteId,
        quantidade,
        estornoDe,
        referencia,
        motivo,
        usuario.id());
  }
}
