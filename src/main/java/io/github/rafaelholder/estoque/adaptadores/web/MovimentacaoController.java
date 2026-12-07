package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.ConsultaServico;
import io.github.rafaelholder.estoque.aplicacao.MovimentacaoServico;
import io.github.rafaelholder.estoque.aplicacao.OperacaoResultado;
import io.github.rafaelholder.estoque.dominio.Usuario;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Movimentações", description = "Entradas, saídas, transferências e estornos")
class MovimentacaoController {

  private final ComandoIdempotente idempotente;
  private final MovimentacaoServico servico;
  private final ConsultaServico consulta;

  MovimentacaoController(
      ComandoIdempotente idempotente, MovimentacaoServico servico, ConsultaServico consulta) {
    this.idempotente = idempotente;
    this.servico = servico;
    this.consulta = consulta;
  }

  @PostMapping("/depositos/{depositoId}/entradas")
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR')")
  @Operation(
      summary = "Registra uma entrada",
      description =
          "Cria o lote se ele não existir. Produto que controla validade exige a validade (RN-09)."
              + " Exige Idempotency-Key (RN-08).")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = OperacaoResultado.class)))
  ResponseEntity<String> entrada(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Entrada r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () ->
            servico.registrarEntrada(
                usuario,
                depositoId,
                r.produtoId(),
                r.lote(),
                r.validade(),
                r.quantidade(),
                r.referencia()));
  }

  @PostMapping("/depositos/{depositoId}/saidas")
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR')")
  @Operation(
      summary = "Registra uma saída",
      description =
          "Consome os lotes que vencem primeiro (RN-02), ignora lotes vencidos (RN-09) e recusa"
              + " saída maior que o disponível (RN-01).")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = OperacaoResultado.class)))
  ResponseEntity<String> saida(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Saida r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () ->
            servico.registrarSaida(
                usuario, depositoId, r.produtoId(), r.quantidade(), r.referencia()));
  }

  @PostMapping("/transferencias")
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR')")
  @Operation(summary = "Transfere entre depósitos", description = "Atômica (RN-03): tudo ou nada.")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = OperacaoResultado.class)))
  ResponseEntity<String> transferencia(
      @Parameter(hidden = true) Usuario usuario,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Transferencia r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () ->
            servico.transferir(
                usuario,
                r.origemId(),
                r.destinoId(),
                r.produtoId(),
                r.quantidade(),
                r.referencia()));
  }

  @PostMapping("/operacoes/{operacaoId}/estorno")
  @PreAuthorize("hasRole('GESTOR')")
  @Operation(
      summary = "Estorna uma operação",
      description =
          "Grava o movimento inverso (RN-04). Cada operação só pode ser estornada uma vez.")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = OperacaoResultado.class)))
  ResponseEntity<String> estorno(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID operacaoId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Estorno r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () -> servico.estornar(usuario, operacaoId, r.motivo()));
  }

  @GetMapping("/operacoes/{operacaoId}")
  @PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR', 'AUDITOR')")
  @Operation(summary = "Consulta uma operação e suas movimentações")
  OperacaoResultado operacao(
      @Parameter(hidden = true) Usuario usuario, @PathVariable UUID operacaoId) {
    return consulta.operacao(usuario, operacaoId);
  }
}
