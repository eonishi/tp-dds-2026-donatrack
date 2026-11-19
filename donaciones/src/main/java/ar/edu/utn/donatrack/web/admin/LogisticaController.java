package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.flota.Ruta;
import ar.edu.utn.donatrack.domain.seguimiento.LogisticaNoDisponibleException;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Sesiones;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.Context;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Rutas de reparto de la administración, operadas en logística por GraphQL con la sesión de la
 * persona administradora, igual que el CRUD de camiones.
 */
public class LogisticaController {
  private static final Map<String, String> AVISOS =
      Map.of(
          "iniciada",
          "Iniciamos la ruta: logística avisa que sus donaciones salen en traslado.",
          "finalizada",
          "Finalizamos la ruta.");

  private final FlotaLogistica flota;

  public LogisticaController(FlotaLogistica flota) {
    this.flota = flota;
  }

  public void routes() {
    get("/rutas", this::rutas, Role.ADMIN);
    post("/rutas/{id}/inicio", ctx -> operar(ctx, flota::iniciarRuta, "iniciada"), Role.ADMIN);
    post("/rutas/{id}/fin", ctx -> operar(ctx, flota::finalizarRuta, "finalizada"), Role.ADMIN);
  }

  private void rutas(Context ctx) {
    Map<String, Object> modelo = Vistas.modelo(Vistas.usuario(ctx));
    Optional.ofNullable(ctx.queryParam("ok"))
        .map(AVISOS::get)
        .ifPresent(aviso -> modelo.put("flash", aviso));
    render(ctx, modelo);
  }

  private void operar(Context ctx, BiConsumer<String, String> operacion, String aviso) {
    Usuario usuario = Vistas.usuario(ctx);
    try {
      operacion.accept(Sesiones.token(ctx), ctx.pathParam("id"));
    } catch (IllegalArgumentException | LogisticaNoDisponibleException e) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("error", e.getMessage());
      ctx.status(400);
      render(ctx, modelo);
      return;
    }
    ctx.redirect("/rutas?ok=" + aviso);
  }

  private void render(Context ctx, Map<String, Object> modelo) {
    try {
      modelo.put("rutas", flota.rutas(Sesiones.token(ctx)).stream().map(RutaVista::new).toList());
    } catch (IllegalArgumentException | LogisticaNoDisponibleException e) {
      modelo.put("rutas", List.of());
      modelo.putIfAbsent("error", "No pudimos consultar las rutas a logística: " + e.getMessage());
    }
    ctx.render("rutas", modelo);
  }

  /** Una ruta con su estado y su carga ya redactados (getters para Handlebars). */
  public static final class RutaVista {
    private final Ruta ruta;

    RutaVista(Ruta ruta) {
      this.ruta = ruta;
    }

    public String getId() {
      return ruta.getId();
    }

    public String getPatente() {
      return ruta.getPatente();
    }

    public List<String> getDirecciones() {
      return ruta.getDirecciones();
    }

    public boolean isEnCurso() {
      return ruta.isEnCurso();
    }

    public String getEstado() {
      return ruta.isEnCurso() ? "En curso" : "Planificada";
    }

    public String getCarga() {
      int cantidad = ruta.getDonaciones();
      return cantidad + (cantidad == 1 ? " donación" : " donaciones");
    }
  }
}
