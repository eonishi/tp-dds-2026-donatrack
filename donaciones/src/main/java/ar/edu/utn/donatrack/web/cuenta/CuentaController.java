package ar.edu.utn.donatrack.web.cuenta;

import static io.javalin.apibuilder.ApiBuilder.get;

import ar.edu.utn.donatrack.domain.notificaciones.AvisoBandeja;
import ar.edu.utn.donatrack.domain.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Seguimiento;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.Context;
import io.javalin.security.RouteRole;
import java.util.List;
import java.util.Map;

/**
 * Recursos que donantes y entidades comparten con distinto alcance: la bandeja de avisos y el
 * seguimiento de las entregas en camino. Una sola ruta por recurso; el alcance sale de la sesión.
 */
public class CuentaController {
  private static final RouteRole[] DONANTE_O_ENTIDAD = {Role.DONANTE, Role.BENEFICIARIO};

  private final AlcanceCuenta.PorRol alcances;
  private final BandejaNotificacionesRepository bandeja;
  private final Seguimiento seguimiento;

  public CuentaController(
      AlcanceCuenta.PorRol alcances,
      BandejaNotificacionesRepository bandeja,
      Seguimiento seguimiento) {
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
    bandeja(ctx, usuario, alcances.de(usuario).avisos(), bandeja);
  }

  private void seguimiento(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceCuenta alcance = alcances.de(usuario);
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

  /**
   * Muestra la bandeja de avisos y los marca como leídos. Los que no se habían leído se resaltan
   * esta vez.
   */
  private static void bandeja(
      Context ctx,
      Usuario usuario,
      List<AvisoBandeja> avisos,
      BandejaNotificacionesRepository repositorio) {
    List<AvisoVista> vistas = avisos.stream().map(AvisoVista::new).toList();
    repositorio.marcarLeidos(avisos);
    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("avisos", vistas);
    modelo.put("nuevos", vistas.stream().filter(AvisoVista::isNuevo).count());
    ctx.render("notificaciones", modelo);
  }

  /** Un aviso de la bandeja (getters para Handlebars). */
  public static final class AvisoVista {
    private final String mensaje;
    private final String fecha;
    private final boolean nuevo;

    AvisoVista(AvisoBandeja aviso) {
      this.mensaje = aviso.getMensaje();
      this.fecha = Formato.FECHA_HORA.format(aviso.getFecha());
      this.nuevo = !aviso.isLeido();
    }

    public String getMensaje() {
      return mensaje;
    }

    public String getFecha() {
      return fecha;
    }

    public boolean isNuevo() {
      return nuevo;
    }
  }
}
