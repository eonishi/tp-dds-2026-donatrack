package ar.edu.utn.donatrack.web.controller;

import static io.javalin.apibuilder.ApiBuilder.get;

import ar.edu.utn.donatrack.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import io.javalin.http.Context;
import io.javalin.security.RouteRole;
import java.util.Map;

/**
 * Recursos que donantes y entidades comparten con distinto alcance: la bandeja de avisos y el
 * seguimiento de las entregas en camino. Una sola ruta por recurso; el alcance sale de la sesión.
 */
public class CuentaVistasController {
  private static final RouteRole[] DONANTE_O_ENTIDAD = {Role.DONANTE, Role.BENEFICIARIO};

  private final Alcance.PorRol alcances;
  private final BandejaNotificacionesRepository bandeja;
  private final Seguimiento seguimiento;

  CuentaVistasController(
      Alcance.PorRol alcances, BandejaNotificacionesRepository bandeja, Seguimiento seguimiento) {
    this.alcances = alcances;
    this.bandeja = bandeja;
    this.seguimiento = seguimiento;
  }

  public void routes() {
    get("/notificaciones", this::notificaciones, DONANTE_O_ENTIDAD);
    get("/seguimiento", this::seguimiento, DONANTE_O_ENTIDAD);
    get("/seguimiento/posiciones", this::posiciones, DONANTE_O_ENTIDAD);
  }

  private void notificaciones(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Vistas.bandeja(ctx, usuario, alcances.de(usuario).avisos(), bandeja);
  }

  private void seguimiento(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Alcance alcance = alcances.de(usuario);
    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("entregas", seguimiento.entregas(alcance.donaciones()));
    modelo.put("posiciones", "/seguimiento/posiciones");
    modelo.put("vistaEntidad", alcance.esEntidad());
    ctx.render("seguimiento", modelo);
  }

  private void posiciones(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    ctx.json(seguimiento.entregas(alcances.de(usuario).donaciones()));
  }
}
