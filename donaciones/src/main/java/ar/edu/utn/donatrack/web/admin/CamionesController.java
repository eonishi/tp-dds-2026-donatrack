package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.flota.Camion;
import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.seguimiento.LogisticaNoDisponibleException;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Sesiones;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.Context;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Administración de camiones (#59), operada en logística por GraphQL. */
public class CamionesController {
  private static final Map<String, String> AVISOS =
      Map.of("camion", "Guardamos el camión.", "eliminado", "Eliminamos el camión.");

  private final FlotaLogistica flota;

  public CamionesController(FlotaLogistica flota) {
    this.flota = flota;
  }

  public void routes() {
    get("/camiones", this::camiones, Role.ADMIN);
    post("/camiones", this::guardar, Role.ADMIN);
    post("/camiones/{patente}/eliminar", this::eliminar, Role.ADMIN);
  }

  private void camiones(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Map<String, Object> modelo = Vistas.modelo(usuario);
    Vistas.aviso(ctx, AVISOS, modelo);
    render(ctx, modelo);
  }

  private void guardar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    String patente = Optional.ofNullable(ctx.formParam("patente")).orElse("").trim().toUpperCase();
    try {
      if (!patente.matches("[A-Z0-9]{6,7}")) {
        throw new IllegalArgumentException("La patente tiene que tener 6 o 7 letras y números.");
      }
      Camion camion =
          new Camion(
              patente,
              positivo(ctx.formParam("volumen"), "el volumen"),
              positivo(ctx.formParam("altura"), "la altura"),
              positivo(ctx.formParam("capacidad"), "la capacidad de carga"));
      if ("editar".equals(ctx.formParam("modo"))) {
        flota.actualizar(sesion(ctx), camion);
      } else {
        flota.crear(sesion(ctx), camion);
      }
    } catch (IllegalArgumentException | LogisticaNoDisponibleException e) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("error", e.getMessage());
      modelo.put("form", Map.of("patente", patente));
      ctx.status(400);
      render(ctx, modelo);
      return;
    }
    ctx.redirect("/camiones?ok=camion");
  }

  private void eliminar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    try {
      flota.eliminar(sesion(ctx), ctx.pathParam("patente"));
    } catch (IllegalArgumentException | LogisticaNoDisponibleException e) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("error", e.getMessage());
      ctx.status(400);
      render(ctx, modelo);
      return;
    }
    ctx.redirect("/camiones?ok=eliminado");
  }

  private void render(Context ctx, Map<String, Object> modelo) {
    try {
      modelo.put(
          "camiones",
          flota.camiones(sesion(ctx)).stream()
              .sorted(Comparator.comparing(Camion::getPatente))
              .toList());
    } catch (IllegalArgumentException | LogisticaNoDisponibleException e) {
      modelo.put("camiones", List.of());
      modelo.putIfAbsent("error", "No pudimos consultar la flota a logística: " + e.getMessage());
    }
    ctx.render("admin-camiones", modelo);
  }

  private static String sesion(Context ctx) {
    return Sesiones.token(ctx);
  }

  private static double positivo(String valor, String campo) {
    try {
      double numero = Double.parseDouble(Optional.ofNullable(valor).orElse("").replace(',', '.'));
      if (!Double.isFinite(numero) || numero <= 0) {
        throw new NumberFormatException();
      }
      return numero;
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Indicá " + campo + " con un número mayor a cero.");
    }
  }
}
