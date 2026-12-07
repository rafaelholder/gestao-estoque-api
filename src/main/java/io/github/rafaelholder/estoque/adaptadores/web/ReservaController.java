package io.github.rafaelholder.estoque.adaptadores.web;

import io.github.rafaelholder.estoque.aplicacao.ReservaResultado;
import io.github.rafaelholder.estoque.aplicacao.ReservaServico;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('OPERADOR', 'GESTOR')")
@Tag(name = "Reservas", description = "Separação de estoque para pedidos (RN-06, RN-10)")
class ReservaController {

  private final ComandoIdempotente idempotente;
  private final ReservaServico servico;

  ReservaController(ComandoIdempotente idempotente, ReservaServico servico) {
    this.idempotente = idempotente;
    this.servico = servico;
  }

  @PostMapping("/depositos/{depositoId}/reservas")
  @Operation(
      summary = "Reserva estoque",
      description = "Sai do disponível na hora e expira em 30 minutos.")
  @ApiResponse(
      responseCode = "201",
      content = @Content(schema = @Schema(implementation = ReservaResultado.class)))
  ResponseEntity<String> reservar(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID depositoId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      @Valid @RequestBody Requisicoes.Reserva r,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        r,
        HttpStatus.CREATED,
        () -> servico.reservar(usuario, depositoId, r.produtoId(), r.quantidade(), r.referencia()));
  }

  @PostMapping("/reservas/{reservaId}/consumo")
  @Operation(summary = "Consome a reserva (baixa o estoque reservado)")
  @ApiResponse(
      responseCode = "200",
      content = @Content(schema = @Schema(implementation = ReservaResultado.class)))
  ResponseEntity<String> consumir(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID reservaId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        null,
        HttpStatus.OK,
        () -> servico.consumir(usuario, reservaId));
  }

  @PostMapping("/reservas/{reservaId}/cancelamento")
  @Operation(summary = "Cancela a reserva (devolve ao disponível)")
  @ApiResponse(
      responseCode = "200",
      content = @Content(schema = @Schema(implementation = ReservaResultado.class)))
  ResponseEntity<String> cancelar(
      @Parameter(hidden = true) Usuario usuario,
      @PathVariable UUID reservaId,
      @RequestHeader(name = ComandoIdempotente.CABECALHO, required = false) String chave,
      HttpServletRequest requisicao) {
    return idempotente.executar(
        requisicao,
        usuario,
        chave,
        null,
        HttpStatus.OK,
        () -> servico.cancelar(usuario, reservaId));
  }
}
