package io.github.rafaelholder.estoque.aplicacao;

import io.github.rafaelholder.estoque.aplicacao.porta.AuditoriaPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Deposito;
import io.github.rafaelholder.estoque.aplicacao.porta.DepositoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.Movimentacao;
import io.github.rafaelholder.estoque.aplicacao.porta.MovimentacaoPorta;
import io.github.rafaelholder.estoque.aplicacao.porta.RegistroAuditoria;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoLote;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoPorta;
import io.github.rafaelholder.estoque.dominio.RecursoNaoEncontradoException;
import io.github.rafaelholder.estoque.dominio.Usuario;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ConsultaServico {

  private final DepositoPorta depositos;
  private final SaldoPorta saldos;
  private final MovimentacaoPorta movimentacoes;
  private final AuditoriaPorta auditoria;
  private final ControleDeAcesso acesso;

  public ConsultaServico(
      DepositoPorta depositos,
      SaldoPorta saldos,
      MovimentacaoPorta movimentacoes,
      AuditoriaPorta auditoria,
      ControleDeAcesso acesso) {
    this.depositos = depositos;
    this.saldos = saldos;
    this.movimentacoes = movimentacoes;
    this.auditoria = auditoria;
    this.acesso = acesso;
  }

  public List<Deposito> depositos(Usuario usuario) {
    return depositos.doUsuario(usuario.id());
  }

  public List<SaldoLote> saldos(Usuario usuario, UUID depositoId, UUID produtoId) {
    acesso.exigir(usuario, depositoId);
    return saldos.listar(depositoId, produtoId);
  }

  public Pagina<Movimentacao> movimentacoes(
      Usuario usuario, UUID depositoId, UUID produtoId, UUID cursor, int limite) {
    acesso.exigir(usuario, depositoId);
    return Pagina.de(
        movimentacoes.listar(depositoId, produtoId, cursor, Pagina.maisUm(limite)),
        limite,
        m -> m.id().toString());
  }

  public OperacaoResultado operacao(Usuario usuario, UUID operacaoId) {
    List<Movimentacao> movs = movimentacoes.daOperacao(operacaoId);
    if (movs.isEmpty()) {
      throw new RecursoNaoEncontradoException("Operação", operacaoId);
    }
    movs.stream()
        .map(Movimentacao::depositoId)
        .distinct()
        .forEach(d -> {
          if (!depositos.usuarioTemAcesso(usuario.id(), d)) {
            throw new RecursoNaoEncontradoException("Operação", operacaoId);
          }
        });
    return new OperacaoResultado(operacaoId, movs);
  }

  public Pagina<RegistroAuditoria> auditoria(UUID cursor, int limite) {
    return Pagina.de(
        auditoria.listar(cursor, Pagina.maisUm(limite)), limite, r -> r.id().toString());
  }
}
