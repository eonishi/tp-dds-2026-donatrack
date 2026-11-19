package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Donaciones vencidas en depósito (#57): las lista y las marca como vencidas. */
public class VencidasController implements WithSimplePersistenceUnit {
  private static final Map<String, String> AVISOS =
      Map.of(
          "vencida", "Marcamos la donación como vencida.",
          "vencidas", "Marcamos como vencidas las donaciones con fecha pasada.");

  private final DonacionesRepository donaciones;
  private final PropuestaRepository propuestas;
  private final Clock clock;

  public VencidasController(
      DonacionesRepository donaciones, PropuestaRepository propuestas, Clock clock) {
    this.donaciones = donaciones;
    this.propuestas = propuestas;
    this.clock = clock;
  }

  public void routes() {
    get("/vencidas", this::vencidas, Role.ADMIN);
    post("/vencidas", this::marcarTodasVencidas, Role.ADMIN);
    post("/vencidas/{id}", this::marcarVencida, Role.ADMIN);
  }

  private void vencidas(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    LocalDate hoy = LocalDate.now(clock);
    List<DepositoVista> enDeposito =
        donaciones.getDonacionesEnEstado(EstadoDonacion.EN_DEPOSITO).stream()
            .map(d -> new DepositoVista(d, hoy))
            .sorted(
                Comparator.comparing(DepositoVista::isVencida)
                    .reversed()
                    .thenComparing(DepositoVista::orden))
            .toList();
    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("donaciones", enDeposito);
    modelo.put("vencidas", enDeposito.stream().filter(DepositoVista::isVencida).count());
    Vistas.aviso(ctx, AVISOS, modelo);
    ctx.render("admin-vencidas", modelo);
  }

  private void marcarVencida(Context ctx) {
    Vistas.usuario(ctx);
    vencer(List.of(Vistas.donacionDeRuta(ctx, donaciones)));
    ctx.redirect("/vencidas?ok=vencida");
  }

  private void marcarTodasVencidas(Context ctx) {
    Vistas.usuario(ctx);
    LocalDate hoy = LocalDate.now(clock);
    vencer(
        donaciones.getDonacionesEnEstado(EstadoDonacion.EN_DEPOSITO).stream()
            .filter(d -> new DepositoVista(d, hoy).isVencida())
            .toList());
    ctx.redirect("/vencidas?ok=vencidas");
  }

  private void vencer(List<Donacion> vencidas) {
    withTransaction(
        () ->
            vencidas.forEach(
                d -> {
                  d.marcarVencida();
                  propuestas.remove(d);
                  donaciones.save(d);
                }));
  }

  /** Una donación en depósito (getters para Handlebars). */
  public static final class DepositoVista {
    private final Donacion donacion;
    private final LocalDate vence;
    private final boolean vencida;

    DepositoVista(Donacion donacion, LocalDate hoy) {
      this.donacion = donacion;
      this.vence = donacion.getBienes().isEmpty() ? null : donacion.getFechaVencimiento();
      this.vencida = vence != null && donacion.estaVencida(hoy);
    }

    LocalDate orden() {
      return vence == null ? LocalDate.MAX : vence;
    }

    public String getId() {
      return donacion.getId().toString();
    }

    public List<String> getBienes() {
      return Formato.bienes(donacion);
    }

    public String getVence() {
      return vence == null ? "" : Formato.FECHA.format(vence);
    }

    public boolean isVencida() {
      return vencida;
    }
  }
}
