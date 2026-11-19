package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDiferido;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.propuestas.EntidadFueraDeRankingException;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaDeAsignacion;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import ar.edu.utn.donatrack.domain.propuestas.ServicioMatchmakingDonaciones;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Asignación de entidad final desde las propuestas del matchmaking (#58). */
public class AsignacionesController implements WithSimplePersistenceUnit {
  private static final Map<String, String> AVISOS =
      Map.of(
          "asignada", "Asignamos la donación y avisamos a la donante y a la entidad.",
          "propuestas", "Generamos las propuestas para las donaciones en depósito.",
          "propuesta", "Generamos la propuesta para la donación.");

  private final DonacionesRepository donaciones;
  private final BeneficiariosRepository entidades;
  private final PropuestaRepository propuestas;
  private final ServicioMatchmakingDonaciones matchmaking;
  private final ServicioNotificaciones notificaciones;
  private final Clock clock;

  public AsignacionesController(
      DonacionesRepository donaciones,
      BeneficiariosRepository entidades,
      PropuestaRepository propuestas,
      ServicioMatchmakingDonaciones matchmaking,
      ServicioNotificaciones notificaciones,
      Clock clock) {
    this.donaciones = donaciones;
    this.entidades = entidades;
    this.propuestas = propuestas;
    this.matchmaking = matchmaking;
    this.notificaciones = notificaciones;
    this.clock = clock;
  }

  public void routes() {
    get("/asignaciones", this::asignaciones, Role.ADMIN);
    post("/asignaciones", this::generarPropuestas, Role.ADMIN);
    // El select no puede escribir en la ruta sin JS: el formulario manda la donación como campo.
    post("/asignaciones/donaciones", this::matchmakingElegido, Role.ADMIN);
    post("/asignaciones/donaciones/{id}", this::matchmakingDeDonacion, Role.ADMIN);
    post("/asignaciones/{id}", this::asignar, Role.ADMIN);
  }

  private void asignaciones(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Map<String, Object> modelo = Vistas.modelo(usuario);
    Vistas.aviso(ctx, AVISOS, modelo);
    render(ctx, modelo, null, null, null);
  }

  private void render(
      Context ctx, Map<String, Object> modelo, UUID conError, String error, String elegida) {
    List<Donacion> enDeposito = donaciones.getDonacionesEnEstado(EstadoDonacion.EN_DEPOSITO);
    modelo.put("propuestas", propuestasVista(conError, error));
    modelo.put(
        "sinPropuesta",
        enDeposito.stream().filter(d -> propuestas.findPendingByDonacion(d).isEmpty()).count());
    modelo.put(
        "enDeposito",
        enDeposito.stream()
            .map(
                d ->
                    Vistas.opcion(
                        d.getId().toString(),
                        String.join(", ", Formato.bienes(d)),
                        d.getId().toString().equals(elegida)))
            .toList());
    ctx.render("admin-asignaciones", modelo);
  }

  private void matchmakingElegido(Context ctx) {
    ejecutarMatchmaking(ctx, ctx.formParam("donacion"));
  }

  private void matchmakingDeDonacion(Context ctx) {
    ejecutarMatchmaking(ctx, ctx.pathParam("id"));
  }

  private void ejecutarMatchmaking(Context ctx, String id) {
    Usuario usuario = Vistas.usuario(ctx);
    try {
      Donacion donacion =
          uuid(id)
              .flatMap(donaciones::findById)
              .orElseThrow(() -> new IllegalArgumentException("Elegí una donación en depósito."));
      withTransaction(
          () -> matchmaking.ejecutarMatchmakingParaDonacion(donacion, LocalDate.now(clock)));
    } catch (IllegalArgumentException | IllegalStateException e) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("errorMatchmaking", e.getMessage());
      ctx.status(400);
      render(ctx, modelo, null, null, id);
      return;
    }
    ctx.redirect("/asignaciones?ok=propuesta");
  }

  private void generarPropuestas(Context ctx) {
    Vistas.usuario(ctx);
    withTransaction(() -> matchmaking.ejecutarMatchmakingTotal(LocalDate.now(clock)));
    ctx.redirect("/asignaciones?ok=propuestas");
  }

  private void asignar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Donacion donacion = Vistas.donacionDeRuta(ctx, donaciones);
    Optional<EntidadBeneficiaria> entidad =
        Optional.ofNullable(ctx.formParam("entidad"))
            .flatMap(AsignacionesController::numero)
            .flatMap(entidades::findById);
    PublicadorDiferido publicador = notificaciones.publicadorDiferido();
    try {
      EntidadBeneficiaria elegida =
          entidad.orElseThrow(() -> new IllegalArgumentException("Elegí una entidad."));
      withTransaction(
          () ->
              matchmaking.confirmarAsignacionAdministrativa(
                  donacion, elegida, LocalDate.now(clock), publicador));
    } catch (IllegalArgumentException | IllegalStateException e) {
      String mensaje =
          e instanceof EntidadFueraDeRankingException
              ? "Esa entidad no está entre las propuestas para esta donación."
              : e.getMessage();
      ctx.status(400);
      render(ctx, Vistas.modelo(usuario), donacion.getId(), mensaje, null);
      return;
    }
    publicador.enviarPendientes();
    ctx.redirect("/asignaciones?ok=asignada");
  }

  private List<PropuestaVista> propuestasVista(UUID conError, String error) {
    return matchmaking.obtenerPropuestasPendientes().stream()
        .map(
            p ->
                donaciones
                    .findById(p.getDonacion().getId())
                    .filter(Donacion::esAsignable)
                    .map(d -> new PropuestaVista(d, p, d.getId().equals(conError) ? error : null)))
        .flatMap(Optional::stream)
        .toList();
  }

  private static Optional<UUID> uuid(String valor) {
    try {
      return Optional.ofNullable(valor).map(UUID::fromString);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private static Optional<Long> numero(String valor) {
    try {
      return Optional.of(Long.parseLong(valor));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  /** Una propuesta pendiente con sus entidades candidatas (getters para Handlebars). */
  public static final class PropuestaVista {
    private final Donacion donacion;
    private final List<Candidato> candidatos;
    private final String error;

    PropuestaVista(Donacion donacion, PropuestaDeAsignacion propuesta, String error) {
      this.donacion = donacion;
      this.error = error;
      List<Candidato> lista = new ArrayList<>();
      propuesta
          .getCandidatos()
          .forEach(
              c ->
                  lista.add(
                      new Candidato(
                          c.getEntidadBeneficiaria().getId(),
                          c.getEntidadBeneficiaria().getRazonSocial(),
                          c.getPuntaje(),
                          lista.size() + 1)));
      this.candidatos = lista;
    }

    public String getId() {
      return donacion.getId().toString();
    }

    public List<String> getBienes() {
      return Formato.bienes(donacion);
    }

    public List<Candidato> getCandidatos() {
      return candidatos;
    }

    public String getError() {
      return error;
    }
  }

  /**
   * Una entidad candidata con su posición en el ranking. La primera es la mejor puntuada y queda
   * elegida por defecto, pero se puede elegir cualquiera.
   */
  public static final class Candidato {
    private final Long id;
    private final String nombre;
    private final int puntaje;
    private final int posicion;

    Candidato(Long id, String nombre, int puntaje, int posicion) {
      this.id = id;
      this.nombre = nombre;
      this.puntaje = puntaje;
      this.posicion = posicion;
    }

    public Long getId() {
      return id;
    }

    public String getNombre() {
      return nombre;
    }

    public int getPuntaje() {
      return puntaje;
    }

    public String getPosicion() {
      return posicion + ".º";
    }

    public boolean isPrimera() {
      return posicion == 1;
    }
  }
}
