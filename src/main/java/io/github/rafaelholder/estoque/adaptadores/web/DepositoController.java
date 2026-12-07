package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.ConsultaServico;
import io.github.rafaelholder.estoque.aplicacao.Pagina;
import io.github.rafaelholder.estoque.aplicacao.porta.Deposito;
import io.github.rafaelholder.estoque.aplicacao.porta.Movimentacao;
import io.github.rafaelholder.estoque.aplicacao.porta.SaldoLote;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/depositos")
@PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR', 'AUDITOR')")
@Tag(name = "Depósitos e saldos")
class DepositoController {

  private final ConsultaServico consulta;

  DepositoController(ConsultaServico consulta) {
    this.consulta = consulta;
  }

  @GetMapping
  @Operation(summary = "Depósitos que você pode acessar")
  List<Deposito> depositos(@Parameter(hidden = true) Usuario usuario) {
    return consulta.depositos(usuario);
  }

  @GetMapping("/{depositoId}/saldos")
  @Operation(
      summary = "Saldo por lote",
      description = "disponivel = quantidade - reservado (RN-10). Filtre por produto se quiser.")
  List<SaldoLote> saldos(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestParam(required = false) UUID produtoId) {
    return consulta.saldos(usuario, depositoId, produtoId);
  }

  @GetMapping("/{depositoId}/movimentacoes")
  @Operation(
      summary = "Histórico de movimentações",
      description = "Do mais novo ao mais velho. Para a próxima página, envie o proximoCursor.")
  Pagina<Movimentacao> movimentacoes(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestParam(required = false) UUID produtoId,
      @RequestParam(required = false) UUID cursor,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limite) {
    return consulta.movimentacoes(usuario, depositoId, produtoId, cursor, limite);
  }
}
