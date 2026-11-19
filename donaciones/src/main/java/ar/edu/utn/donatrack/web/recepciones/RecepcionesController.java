package ar.edu.utn.donatrack.web.recepciones;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion;
import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDiferido;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.FotosDelFormulario;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Vista de la entidad beneficiaria para confirmar la recepción de sus donaciones con fotos, o
 * avisar que llegó con problemas.
 */
public class RecepcionesController implements WithSimplePersistenceUnit {
  private static final Logger LOGGER = LoggerFactory.getLogger(RecepcionesController.class);
  private static final Map<String, String> AVISOS =
      Map.of(
          "confirmada", "¡Listo! Registramos la recepción y avisamos a la persona donante.",
          "reportada", "Registramos el problema con la entrega. El equipo de DonaTrack lo revisa.");

  private final DonacionesRepository donaciones;
  private final FotosRecepcion fotos;
  private final ServicioNotificaciones notificaciones;

  public RecepcionesController(
      DonacionesRepository donaciones,
      FotosRecepcion fotos,
      ServicioNotificaciones notificaciones) {
    this.donaciones = donaciones;
    this.fotos = fotos;
    this.notificaciones = notificaciones;
  }

  public void routes() {
    get("/recepciones", this::listar, Role.BENEFICIARIO);
    post("/recepciones/{id}/confirmacion", this::confirmar, Role.BENEFICIARIO);
    post("/recepciones/{id}/falla", this::reportar, Role.BENEFICIARIO);
  }

  private void listar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Map<String, Object> modelo = modelo(usuario, null, null);
    Optional.ofNullable(ctx.queryParam("ok"))
        .map(AVISOS::get)
        .ifPresent(aviso -> modelo.put("flash", aviso));
    ctx.render("entidad-recepciones", modelo);
  }

  private void confirmar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Donacion donacion = donacionPropia(ctx, usuario);
    PublicadorDiferido publicador = notificaciones.publicadorDiferido();
    try {
      exigirEnCamino(donacion);
      List<String> urls = fotos.guardar(donacion.getId(), FotosDelFormulario.de(ctx));
      withTransaction(
          () -> {
            urls.forEach(donacion::agregarFoto);
            donacion.confirmarEntrega(publicador);
            donaciones.save(donacion);
          });
    } catch (IllegalArgumentException | IllegalStateException e) {
      conError(ctx, usuario, donacion, e.getMessage());
      return;
    } catch (IOException e) {
      LOGGER.warn("No se pudieron guardar las fotos de {}", donacion.getId(), e);
      conError(ctx, usuario, donacion, "No pudimos guardar las fotos. Probá de nuevo en un rato.");
      return;
    }
    publicador.enviarPendientes();
    ctx.redirect("/recepciones?ok=confirmada");
  }

  private void reportar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Donacion donacion = donacionPropia(ctx, usuario);
    String motivo = Optional.ofNullable(ctx.formParam("motivo")).map(String::trim).orElse("");
    PublicadorDiferido publicador = notificaciones.publicadorDiferido();
    try {
      exigirEnCamino(donacion);
      if (motivo.isEmpty()) {
        throw new IllegalArgumentException("Contanos qué pasó con la entrega.");
      }
      withTransaction(
          () -> {
            donacion.reportarFalla(motivo, publicador);
            donaciones.save(donacion);
          });
    } catch (IllegalArgumentException | IllegalStateException e) {
      conError(ctx, usuario, donacion, e.getMessage());
      return;
    }
    publicador.enviarPendientes();
    ctx.redirect("/recepciones?ok=reportada");
  }

  private static void exigirEnCamino(Donacion donacion) {
    if (!donacion.estaEnTraslado()) {
      throw new IllegalStateException("Esta donación ya no está en camino.");
    }
  }

  /** La donación pedida, solo si está asignada a la entidad de la sesión. */
  private Donacion donacionPropia(Context ctx, Usuario usuario) {
    UUID id;
    try {
      id = UUID.fromString(ctx.pathParam("id"));
    } catch (IllegalArgumentException e) {
      throw new NotFoundResponse();
    }
    Long entidadId = usuario.getEntidadId().orElseThrow(NotFoundResponse::new);
    return donaciones
        .findById(id)
        .filter(d -> d.estaAsignadaA(entidadId))
        .orElseThrow(NotFoundResponse::new);
  }

  private void conError(Context ctx, Usuario usuario, Donacion donacion, String mensaje) {
    Map<String, Object> modelo = modelo(usuario, donacion.getId(), mensaje);
    ctx.status(400).render("entidad-recepciones", modelo);
  }

  /** El error, si lo hay, se muestra en la tarjeta de la donación que lo causó. */
  private Map<String, Object> modelo(Usuario usuario, UUID conError, String error) {
    Map<String, Object> modelo = Vistas.modelo(usuario);
    List<Donacion> propias =
        usuario.getEntidadId().map(donaciones::getDonacionesDeEntidad).orElse(List.of()).stream()
            .sorted(Comparator.comparing(Formato::ultimoCambio).reversed())
            .toList();
    modelo.put(
        "enCamino",
        propias.stream()
            .filter(Donacion::estaEnTraslado)
            .map(d -> new RecepcionVista(d, d.getId().equals(conError) ? error : null))
            .toList());
    modelo.put(
        "recibidas",
        propias.stream()
            .filter(Donacion::estaEntregada)
            .map(d -> new RecepcionVista(d, null))
            .toList());
    modelo.put("maximoFotos", FotosRecepcion.MAXIMO_FOTOS);
    return modelo;
  }

  /** Lo que muestra la vista de cada donación (getters para Handlebars). */
  public static final class RecepcionVista {
    private final Donacion donacion;
    private final String error;

    RecepcionVista(Donacion donacion, String error) {
      this.donacion = donacion;
      this.error = error;
    }

    public String getError() {
      return error;
    }

    public String getId() {
      return donacion.getId().toString();
    }

    public List<String> getBienes() {
      return Formato.bienes(donacion);
    }

    public String getCamion() {
      return donacion.getIdCamion().orElse("");
    }

    public String getSalio() {
      return donacion.fechaDeTraslado().map(Formato.FECHA_HORA::format).orElse("");
    }

    public String getRecibida() {
      return donacion.fechaDeEntrega().map(Formato.FECHA_HORA::format).orElse("");
    }

    public List<String> getFotos() {
      return donacion.getFotos().stream().filter(Formato::esFotoMostrable).toList();
    }
  }
}
