package ar.edu.utn.donatrack.web.donaciones;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.donaciones.AdministracionDonaciones;
import ar.edu.utn.donatrack.domain.donaciones.AdministracionDonaciones.Transicion;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.domain.donaciones.HistorialEstado;
import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion;
import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion.FotoSubida;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.FotosDelFormulario;
import ar.edu.utn.donatrack.web.soporte.Seguimiento;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.Context;
import io.javalin.http.ForbiddenResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Las donaciones: listado ({@code /donaciones}) y detalle ({@code /donaciones/{id}}) con el mapa de
 * seguimiento. Una sola ruta para todos los roles; {@link AlcanceDonaciones} decide cuáles ve cada
 * persona. Donante y entidad solo leen.
 *
 * <p>La administración, además, actúa sobre el detalle con un {@code POST} a cada subrecurso:
 * {@code /estado} (cambio de estado con {@link AdministracionDonaciones}, el mismo de la API),
 * {@code /fotos} y {@code /eliminar}. Las rutas llevan guard de rol y el handler lo vuelve a exigir
 * con el alcance; si sale bien redirige con un aviso, y si falla vuelve el detalle con 400, el
 * error y lo cargado.
 */
public class DonacionesController {
  private static final Logger LOGGER = LoggerFactory.getLogger(DonacionesController.class);
  private static final Map<String, String> AVISOS_DETALLE =
      Map.of(
          "estado", "Actualizamos el estado de la donación.",
          "foto", "Agregamos la foto a la donación.");
  private static final Map<String, String> AVISOS_LISTADO =
      Map.of(
          "eliminada",
          "Eliminamos la donación.",
          "carga",
          "Registramos la carga. Los bienes con la misma subcategoría, vencimiento y estado"
              + " quedaron en una misma donación.");

  private final AlcanceDonaciones.PorRol alcances;
  private final SubcategoriasRepository subcategorias;
  private final Seguimiento seguimiento;
  private final AdministracionDonaciones administracion;
  private final FotosRecepcion fotos;

  public DonacionesController(
      AlcanceDonaciones.PorRol alcances,
      SubcategoriasRepository subcategorias,
      Seguimiento seguimiento,
      AdministracionDonaciones administracion,
      FotosRecepcion fotos) {
    this.alcances = alcances;
    this.subcategorias = subcategorias;
    this.seguimiento = seguimiento;
    this.administracion = administracion;
    this.fotos = fotos;
  }

  public void routes() {
    get("/donaciones", this::listado, AlcanceDonaciones.ROLES);
    get("/donaciones/{id}", this::detalle, AlcanceDonaciones.ROLES);
    get("/donaciones/{id}/posiciones", this::posiciones, AlcanceDonaciones.ROLES);
    post("/donaciones/{id}/estado", this::cambiarEstado, Role.ADMIN);
    post("/donaciones/{id}/fotos", this::subirFotos, Role.ADMIN);
    post("/donaciones/{id}/eliminar", this::eliminar, Role.ADMIN);
  }

  /** Las donaciones del alcance, filtradas por estado y por categoría o subcategorías. */
  private void listado(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceDonaciones alcance = alcances.de(usuario);
    Optional<EstadoDonacion> estado = enumerado(EstadoDonacion.class, ctx.queryParam("estado"));
    Optional<Categoria> categoria = enumerado(Categoria.class, ctx.queryParam("categoria"));
    Set<String> elegidas =
        ctx.queryParams("subcategoria").stream()
            .filter(s -> !s.isBlank())
            .collect(Collectors.toSet());

    List<Donacion> todas = alcance.donaciones();
    List<DonacionVista> filtradas =
        todas.stream()
            .filter(d -> estado.map(e -> d.getEstado() == e).orElse(true))
            .filter(d -> categoria.map(c -> tieneBien(d, b -> c == categoriaDe(b))).orElse(true))
            .filter(
                d ->
                    elegidas.isEmpty()
                        || tieneBien(d, b -> elegidas.contains(b.getSubcategoria().getNombre())))
            .sorted(Comparator.comparing(Formato::ultimoCambio).reversed())
            .map(d -> new DonacionVista(d, alcance.muestraDonante()))
            .toList();

    Map<String, Object> modelo = Vistas.modelo(usuario);
    Vistas.aviso(ctx, AVISOS_LISTADO, modelo);
    modelo.put("vista", alcance.vista());
    modelo.put("donaciones", filtradas);
    modelo.put("total", todas.size());
    modelo.put("cantidad", filtradas.size());
    modelo.put("hayFiltros", estado.isPresent() || categoria.isPresent() || !elegidas.isEmpty());
    modelo.put(
        "estados",
        Arrays.stream(EstadoDonacion.values())
            .map(e -> Vistas.opcion(e.name(), Formato.nombre(e), estado.orElse(null) == e))
            .toList());
    modelo.put(
        "categorias",
        Arrays.stream(Categoria.values())
            .map(
                c ->
                    Vistas.opcion(
                        c.name(), Formato.nombreCategoria(c), categoria.orElse(null) == c))
            .toList());
    modelo.put(
        "subcategorias",
        subcategorias.getSubcategorias().stream()
            .filter(s -> categoria.map(c -> s.getCategoria() == c).orElse(true))
            .map(SubCategoria::getNombre)
            .distinct()
            .sorted()
            .map(n -> Vistas.opcion(n, n, elegidas.contains(n)))
            .toList());
    ctx.render("donaciones", modelo);
  }

  /** Detalle con bienes, historial de estados, fotos y, si va en camión, el mapa. */
  private void detalle(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceDonaciones alcance = alcances.de(usuario);
    Donacion donacion = alcances.visible(alcance, ctx.pathParam("id"));

    Map<String, Object> modelo = modeloDetalle(usuario, alcance, donacion, Cargado.VACIO);
    Vistas.aviso(ctx, AVISOS_DETALLE, modelo);
    ctx.render("donacion", modelo);
  }

  private Map<String, Object> modeloDetalle(
      Usuario usuario, AlcanceDonaciones alcance, Donacion donacion, Cargado cargado) {
    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("vista", alcance.vista());
    modelo.put("donacion", new DonacionVista(donacion, alcance.muestraDonante()));
    modelo.put("historial", historial(donacion));
    if (donacion.estaEnTraslado()) {
      modelo.put("posiciones", "/donaciones/" + donacion.getId() + "/posiciones");
    }
    if (alcance.administra()) {
      modelo.put("acciones", new AccionesVista(donacion, cargado));
    }
    return modelo;
  }

  // --- Acciones de la administración ---

  /**
   * Pasa la donación al estado elegido. Solo se aceptan los destinos que ofrece el select ({@link
   * AdministracionDonaciones#destinosPosibles}); el camión y la justificación se exigen acá con un
   * mensaje para la persona, y el dominio los vuelve a validar.
   */
  private void cambiarEstado(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceDonaciones alcance = administracion(usuario);
    Donacion donacion = alcances.visible(alcance, ctx.pathParam("id"));
    Cargado cargado =
        new Cargado(
            texto(ctx.formParam("estado")),
            texto(ctx.formParam("camion")),
            texto(ctx.formParam("justificacion")));
    try {
      EstadoDonacion destino =
          enumerado(EstadoDonacion.class, cargado.estado())
              .filter(AdministracionDonaciones.destinosPosibles(donacion.getEstado())::contains)
              .orElseThrow(
                  () ->
                      new IllegalArgumentException(
                          "Elegí un estado al que pueda pasar la donación."));
      if (destino == EstadoDonacion.EN_TRASLADO && cargado.camion().isEmpty()) {
        throw new IllegalArgumentException("Indicá la patente del camión que la lleva.");
      }
      if (destino == EstadoDonacion.ENTREGA_FALLIDA && cargado.justificacion().isEmpty()) {
        throw new IllegalArgumentException("Contá por qué falló la entrega.");
      }
      administracion.transicionar(
          new Transicion(donacion, destino, cargado.camion(), cargado.justificacion()));
    } catch (IllegalArgumentException | IllegalStateException e) {
      conError(ctx, usuario, alcance, donacion, e.getMessage(), cargado);
      return;
    }
    ctx.redirect("/donaciones/" + donacion.getId() + "?ok=estado");
  }

  /** Sube fotos con la misma validación que la recepción (tipo real, tamaño y cantidad). */
  private void subirFotos(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceDonaciones alcance = administracion(usuario);
    Donacion donacion = alcances.visible(alcance, ctx.pathParam("id"));
    try {
      List<FotoSubida> subidas = FotosDelFormulario.de(ctx);
      if (subidas.isEmpty()) {
        throw new IllegalArgumentException("Elegí una foto para subir.");
      }
      administracion.agregarFotos(donacion, fotos.guardar(donacion.getId(), subidas));
    } catch (IllegalArgumentException | IllegalStateException e) {
      conError(ctx, usuario, alcance, donacion, e.getMessage(), Cargado.VACIO);
      return;
    } catch (IOException e) {
      LOGGER.warn("No se pudieron guardar las fotos de {}", donacion.getId(), e);
      conError(
          ctx,
          usuario,
          alcance,
          donacion,
          "No pudimos guardar las fotos. Probá de nuevo en un rato.",
          Cargado.VACIO);
      return;
    }
    ctx.redirect("/donaciones/" + donacion.getId() + "?ok=foto");
  }

  /** Elimina la donación con sus propuestas; solo mientras está en depósito. */
  private void eliminar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceDonaciones alcance = administracion(usuario);
    Donacion donacion = alcances.visible(alcance, ctx.pathParam("id"));
    try {
      administracion.eliminar(donacion);
    } catch (IllegalStateException e) {
      conError(ctx, usuario, alcance, donacion, e.getMessage(), Cargado.VACIO);
      return;
    }
    ctx.redirect("/donaciones?ok=eliminada");
  }

  /**
   * El alcance de quien actúa, si es el de la administración. El guard de la ruta ya pide el rol;
   * esto cubre una cuenta con más de un rol, cuyo alcance es el del primero (ver {@link
   * AlcanceDonaciones.PorRol#de}).
   */
  private AlcanceDonaciones administracion(Usuario usuario) {
    AlcanceDonaciones alcance = alcances.de(usuario);
    if (!alcance.administra()) {
      throw new ForbiddenResponse("Solo la administración modifica donaciones.");
    }
    return alcance;
  }

  private void conError(
      Context ctx,
      Usuario usuario,
      AlcanceDonaciones alcance,
      Donacion donacion,
      String error,
      Cargado cargado) {
    Map<String, Object> modelo = modeloDetalle(usuario, alcance, donacion, cargado);
    modelo.put("error", error);
    ctx.status(400).render("donacion", modelo);
  }

  private static String texto(String valor) {
    return valor == null ? "" : valor.trim();
  }

  /** Lo que consulta el mapa del detalle: los mismos puntos que {@code /seguimiento}. */
  private void posiciones(Context ctx) {
    AlcanceDonaciones alcance = alcances.de(Vistas.usuario(ctx));
    Donacion donacion = alcances.visible(alcance, ctx.pathParam("id"));
    ctx.json(seguimiento.entregas(List.of(donacion)));
  }

  /** Los cambios de estado, en el orden en que pasaron. */
  private static List<Paso> historial(Donacion donacion) {
    List<HistorialEstado> pasos = donacion.getHistorialEstado();
    return pasos.stream()
        .map(
            h ->
                new Paso(
                    h.getFecha() == null ? "" : Formato.FECHA_HORA.format(h.getFecha()),
                    Formato.nombre(h.getEstadoAlcanzado()),
                    Formato.clase(h.getEstadoAlcanzado()),
                    h.getJustificacion() == null ? "" : h.getJustificacion()))
        .toList();
  }

  private static boolean tieneBien(Donacion donacion, Predicate<Bien> filtro) {
    return donacion.getBienes().stream().anyMatch(filtro);
  }

  private static Categoria categoriaDe(Bien bien) {
    return bien.getSubcategoria().getCategoria();
  }

  private static <E extends Enum<E>> Optional<E> enumerado(Class<E> tipo, String valor) {
    if (valor == null || valor.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(Enum.valueOf(tipo, valor));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  /** Lo que la administración cargó en el formulario de estado, para no perderlo si falla. */
  record Cargado(String estado, String camion, String justificacion) {
    static final Cargado VACIO = new Cargado("", "", "");
  }

  /** Los formularios de la administración en el detalle (getters para Handlebars). */
  public static final class AccionesVista {
    private final Donacion donacion;
    private final Cargado cargado;

    AccionesVista(Donacion donacion, Cargado cargado) {
      this.donacion = donacion;
      this.cargado = cargado;
    }

    /** Los estados a los que puede pasar, armados en el servidor con las reglas del dominio. */
    public List<Vistas.Opcion> getDestinos() {
      return AdministracionDonaciones.destinosPosibles(donacion.getEstado()).stream()
          .map(e -> Vistas.opcion(e.name(), Formato.nombre(e), e.name().equals(cargado.estado())))
          .toList();
    }

    public String getCamion() {
      return cargado.camion();
    }

    public String getJustificacion() {
      return cargado.justificacion();
    }

    public boolean isEliminable() {
      return donacion.esModificable();
    }

    public int getMaximoFotos() {
      return FotosRecepcion.MAXIMO_FOTOS;
    }
  }

  /** Un cambio de estado del historial, ya formateado. */
  public record Paso(String fecha, String estado, String clase, String justificacion) {}

  /** Una donación en el listado o el detalle (getters para Handlebars). */
  public static final class DonacionVista {
    private final Donacion donacion;
    private final boolean muestraDonante;

    DonacionVista(Donacion donacion, boolean muestraDonante) {
      this.donacion = donacion;
      this.muestraDonante = muestraDonante;
    }

    public String getId() {
      return donacion.getId().toString();
    }

    public String getEnlace() {
      return "/donaciones/" + donacion.getId();
    }

    public String getEstado() {
      return Formato.nombre(donacion.getEstado());
    }

    public String getClaseEstado() {
      return Formato.clase(donacion.getEstado());
    }

    public List<String> getBienes() {
      return Formato.bienes(donacion);
    }

    public String getEntidad() {
      EntidadBeneficiaria entidad = donacion.getEntidadBeneficiaria();
      return entidad == null ? "" : entidad.getRazonSocial();
    }

    /** Quién donó: vacío salvo para la administración. */
    public String getDonante() {
      return muestraDonante && donacion.getDonante() != null
          ? Formato.nombreDonante(donacion.getDonante())
          : "";
    }

    public String getActualizada() {
      return Formato.ultimoCambio(donacion).equals(LocalDateTime.MIN)
          ? ""
          : Formato.FECHA_HORA.format(Formato.ultimoCambio(donacion));
    }

    public boolean isEnCamino() {
      return donacion.estaEnTraslado();
    }

    public String getCamion() {
      return donacion.getIdCamion().orElse("");
    }

    public List<String> getFotos() {
      return donacion.getFotos().stream().filter(Formato::esFotoMostrable).toList();
    }
  }
}
