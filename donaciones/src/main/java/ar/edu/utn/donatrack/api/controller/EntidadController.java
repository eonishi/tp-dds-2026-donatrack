package ar.edu.utn.donatrack.api.controller;

import static ar.edu.utn.donatrack.api.mappers.ApiMapper.entidad;
import static ar.edu.utn.donatrack.api.mappers.ApiMapper.ubicacion;
import static io.javalin.apibuilder.ApiBuilder.delete;
import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.path;
import static io.javalin.apibuilder.ApiBuilder.post;
import static io.javalin.apibuilder.ApiBuilder.put;

import ar.edu.utn.donatrack.api.dto.EntidadDtos.EntidadRequest;
import ar.edu.utn.donatrack.api.dto.EntidadDtos.EntidadResponse;
import ar.edu.utn.donatrack.api.error.ApiException;
import ar.edu.utn.donatrack.api.validation.DtoValidator;
import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.donantes.MedioDeContacto;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.ServicioInterno;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import io.javalin.security.RouteRole;
import java.util.List;

public final class EntidadController implements WithSimplePersistenceUnit {
  private final BeneficiariosRepository entidades;
  private final DonacionesRepository donaciones;

  public EntidadController(BeneficiariosRepository entidades, DonacionesRepository donaciones) {
    this.entidades = entidades;
    this.donaciones = donaciones;
  }

  private static final RouteRole[] ADMIN_O_ENTIDAD = {Role.ADMIN, Role.BENEFICIARIO};
  // Logística arma las rutas con la dirección y las coordenadas de la entidad, y nada más: entra
  // con la clave interna solo a esta vista reducida.
  private static final RouteRole[] UBICAN = {Role.ADMIN, ServicioInterno.LOGISTICA};

  public void routes() {
    path(
        "/beneficiarias",
        () -> {
          get(this::listar, ADMIN_O_ENTIDAD);
          post(this::crear, ADMIN_O_ENTIDAD);
          path(
              "/{id}",
              () -> {
                get(this::obtener, ADMIN_O_ENTIDAD);
                put(this::actualizar, ADMIN_O_ENTIDAD);
                delete(this::eliminar, ADMIN_O_ENTIDAD);
                get("/ubicacion", this::ubicacionDe, UBICAN);
              });
        });
  }

  private void listar(Context ctx) {
    ctx.json(entidades.getBeneficiarios().stream().map(this::response).toList());
  }

  private void obtener(Context ctx) {
    ctx.json(response(buscar(entidadId(ctx, "id"))));
  }

  // GET /beneficiarias/{id}/ubicacion: id, dirección y coordenadas (null si no está ubicada).
  private void ubicacionDe(Context ctx) {
    ctx.json(ubicacion(buscar(entidadId(ctx, "id"))));
  }

  private void crear(Context ctx) {
    EntidadRequest request = DtoValidator.validate(ctx.bodyAsClass(EntidadRequest.class));
    validarRazonSocial(request.razonSocial(), null);
    EntidadBeneficiaria nueva =
        new EntidadBeneficiaria(request.razonSocial(), request.direccion(), request.telefono());
    nueva.actualizarDatos(
        request.razonSocial(), request.direccion(), request.telefono(), correos(request));
    EntidadResponse creada = withTransaction(() -> response(entidades.save(nueva)));
    ctx.status(201).json(creada);
  }

  private void actualizar(Context ctx) {
    Long id = entidadId(ctx, "id");
    EntidadBeneficiaria entidad = buscar(id);
    EntidadRequest request = DtoValidator.validate(ctx.bodyAsClass(EntidadRequest.class));
    validarRazonSocial(request.razonSocial(), id);
    entidad.actualizarDatos(
        request.razonSocial(), request.direccion(), request.telefono(), correos(request));
    EntidadResponse actualizada = withTransaction(() -> response(entidades.save(entidad)));
    ctx.json(actualizada);
  }

  private void eliminar(Context ctx) {
    Long id = entidadId(ctx, "id");
    buscar(id);
    if (donaciones.getDonaciones().stream().anyMatch(d -> d.estaAsignadaA(id))) {
      throw ApiException.conflict("No se puede eliminar una entidad con donaciones asignadas.");
    }
    withTransaction(() -> entidades.deleteById(id));
    ctx.status(204);
  }

  private EntidadResponse response(EntidadBeneficiaria entidad) {
    return entidad(entidad);
  }

  private EntidadBeneficiaria buscar(Long id) {
    return entidades
        .findById(id)
        .orElseThrow(() -> ApiException.notFound("Entidad beneficiaria", id));
  }

  private Long entidadId(Context ctx, String parameter) {
    return HttpSupport.longId(ctx, parameter);
  }

  private void validarRazonSocial(String razonSocial, Long actual) {
    if (entidades.getBeneficiarios().stream()
        .anyMatch(
            e -> !e.getId().equals(actual) && e.getRazonSocial().equalsIgnoreCase(razonSocial))) {
      throw ApiException.conflict("Ya existe una entidad con esa razón social.");
    }
  }

  private List<MedioDeContacto> correos(EntidadRequest request) {
    return request.correos() == null
        ? List.of()
        : request.correos().stream().map(MedioDeContacto::correo).toList();
  }
}
