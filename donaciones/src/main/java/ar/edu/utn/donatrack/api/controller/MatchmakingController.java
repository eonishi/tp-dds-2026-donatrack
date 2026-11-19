package ar.edu.utn.donatrack.api.controller;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.path;
import static io.javalin.apibuilder.ApiBuilder.post;
import static io.javalin.apibuilder.ApiBuilder.put;

import ar.edu.utn.donatrack.api.dto.DonacionDtos.DonacionResponse;
import ar.edu.utn.donatrack.api.dto.DonacionDtos.SeleccionEntidadRequest;
import ar.edu.utn.donatrack.api.error.ApiException;
import ar.edu.utn.donatrack.api.mappers.ApiMapper;
import ar.edu.utn.donatrack.api.validation.DtoValidator;
import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDeEventos;
import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDiferido;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.propuestas.EntidadFueraDeRankingException;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaDeAsignacion;
import ar.edu.utn.donatrack.domain.propuestas.ServicioMatchmakingDonaciones;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.ServicioInterno;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import io.javalin.security.RouteRole;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

public final class MatchmakingController implements WithSimplePersistenceUnit {
  private final ServicioMatchmakingDonaciones matchmaking;
  private final DonacionesRepository donaciones;
  private final BeneficiariosRepository entidades;
  private final ServicioNotificaciones notificaciones;
  private final Clock clock;

  public MatchmakingController(
      ServicioMatchmakingDonaciones matchmaking,
      DonacionesRepository donaciones,
      BeneficiariosRepository entidades,
      ServicioNotificaciones notificaciones,
      Clock clock) {
    this.matchmaking = matchmaking;
    this.donaciones = donaciones;
    this.entidades = entidades;
    this.notificaciones = notificaciones;
    this.clock = clock;
  }

  // Como toda ruta bajo /donaciones, logística también entra con la clave interna.
  private static final RouteRole[] SOBRE_DONACION = {
    Role.ADMIN, Role.BENEFICIARIO, ServicioInterno.LOGISTICA
  };

  public void routes() {
    get("/propuestas-asignacion", this::listar, Role.ADMIN, Role.BENEFICIARIO);
    path(
        "/donaciones/{donacionId}",
        () -> {
          post("/propuesta-asignacion", this::ejecutar, SOBRE_DONACION);
          get("/propuesta-asignacion", this::ranking, SOBRE_DONACION);
          put("/propuesta-asignacion", this::seleccionar, SOBRE_DONACION);
        });
  }

  private void listar(Context ctx) {
    ctx.json(matchmaking.obtenerPropuestasPendientes().stream().map(ApiMapper::propuesta).toList());
  }

  private void ejecutar(Context ctx) {
    UUID donacionId = HttpSupport.id(ctx, "donacionId");
    PropuestaDeAsignacion propuesta =
        withTransaction(
            () ->
                matchmaking.ejecutarMatchmakingParaDonacion(
                    donacion(donacionId), LocalDate.now(clock)));
    ctx.status(201).json(ApiMapper.propuesta(propuesta));
  }

  private void ranking(Context ctx) {
    ctx.json(ApiMapper.propuesta(ranking(HttpSupport.id(ctx, "donacionId"))));
  }

  private PropuestaDeAsignacion ranking(UUID donacionId) {
    try {
      return matchmaking.obtenerRankingVigente(donacion(donacionId));
    } catch (IllegalStateException error) {
      throw ApiException.notFound("Ranking de la donación", donacionId);
    }
  }

  private void seleccionar(Context ctx) {
    SeleccionEntidadRequest request = ctx.bodyAsClass(SeleccionEntidadRequest.class);
    Long entidadBeneficiariaId = DtoValidator.validate(request).entidadBeneficiariaId();
    PublicadorDiferido publicador = notificaciones.publicadorDiferido();
    DonacionResponse seleccionada =
        withTransaction(
            () ->
                ApiMapper.donacion(
                    confirmarSeleccion(
                        HttpSupport.id(ctx, "donacionId"), entidadBeneficiariaId, publicador)));
    publicador.enviarPendientes();
    ctx.json(seleccionada);
  }

  private Donacion confirmarSeleccion(
      UUID donacionId, Long entidadId, PublicadorDeEventos publicador) {
    Donacion donacion = donacion(donacionId);
    EntidadBeneficiaria entidad =
        entidades
            .findById(entidadId)
            .orElseThrow(() -> ApiException.notFound("Entidad beneficiaria", entidadId));
    if (donacion.estaAsignadaA(entidadId)) {
      return donacion;
    }
    if (donacion.getEntidadBeneficiaria() != null) {
      throw ApiException.conflict("La donación ya tiene una entidad beneficiaria asignada.");
    }
    try {
      matchmaking.confirmarAsignacionAdministrativa(
          donacion, entidad, LocalDate.now(clock), publicador);
    } catch (EntidadFueraDeRankingException error) {
      throw ApiException.conflict(error.getMessage());
    }
    return donacion;
  }

  private Donacion donacion(UUID id) {
    return donaciones.findById(id).orElseThrow(() -> ApiException.notFound("Donación", id));
  }
}
