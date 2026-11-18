package ar.edu.utn.donatrack.web.controller;

import static io.javalin.apibuilder.ApiBuilder.get;

import ar.edu.utn.donatrack.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.bienes.Bien;
import ar.edu.utn.donatrack.bienes.Categoria;
import ar.edu.utn.donatrack.bienes.SubCategoria;
import ar.edu.utn.donatrack.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.donaciones.Donacion;
import ar.edu.utn.donatrack.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.donaciones.HistorialEstado;
import ar.edu.utn.donatrack.security.Usuario;
import io.javalin.http.Context;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Las donaciones: listado ({@code /donaciones}) y detalle ({@code /donaciones/{id}}) con el mapa de
 * seguimiento. Una sola ruta para todos los roles; {@link AlcanceDonaciones} decide cuáles ve cada
 * persona. Por ahora todo es de lectura: las acciones de la administración llegan después.
 */
public class DonacionesVistasController {
  private final AlcanceDonaciones.PorRol alcances;
  private final SubcategoriasRepository subcategorias;
  private final Seguimiento seguimiento;

  DonacionesVistasController(
      AlcanceDonaciones.PorRol alcances,
      SubcategoriasRepository subcategorias,
      Seguimiento seguimiento) {
    this.alcances = alcances;
    this.subcategorias = subcategorias;
    this.seguimiento = seguimiento;
  }

  public void routes() {
    get("/donaciones", this::listado, AlcanceDonaciones.ROLES);
    get("/donaciones/{id}", this::detalle, AlcanceDonaciones.ROLES);
    get("/donaciones/{id}/posiciones", this::posiciones, AlcanceDonaciones.ROLES);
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
            .sorted(Comparator.comparing(Vistas::ultimoCambio).reversed())
            .map(d -> new DonacionVista(d, alcance.muestraDonante()))
            .toList();

    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("vista", alcance.vista());
    modelo.put("donaciones", filtradas);
    modelo.put("total", todas.size());
    modelo.put("cantidad", filtradas.size());
    modelo.put("hayFiltros", estado.isPresent() || categoria.isPresent() || !elegidas.isEmpty());
    modelo.put(
        "estados",
        Arrays.stream(EstadoDonacion.values())
            .map(e -> Vistas.opcion(e.name(), Vistas.nombre(e), estado.orElse(null) == e))
            .toList());
    modelo.put(
        "categorias",
        Arrays.stream(Categoria.values())
            .map(
                c ->
                    Vistas.opcion(c.name(), Vistas.nombreCategoria(c), categoria.orElse(null) == c))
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

    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("vista", alcance.vista());
    modelo.put("donacion", new DonacionVista(donacion, alcance.muestraDonante()));
    modelo.put("historial", historial(donacion));
    if (donacion.estaEnTraslado()) {
      modelo.put("posiciones", "/donaciones/" + donacion.getId() + "/posiciones");
    }
    ctx.render("donacion", modelo);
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
                    h.getFecha() == null ? "" : Vistas.FECHA_HORA.format(h.getFecha()),
                    Vistas.nombre(h.getEstadoAlcanzado()),
                    Vistas.clase(h.getEstadoAlcanzado()),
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
      return Vistas.nombre(donacion.getEstado());
    }

    public String getClaseEstado() {
      return Vistas.clase(donacion.getEstado());
    }

    public List<String> getBienes() {
      return Vistas.bienes(donacion);
    }

    public String getEntidad() {
      EntidadBeneficiaria entidad = donacion.getEntidadBeneficiaria();
      return entidad == null ? "" : entidad.getRazonSocial();
    }

    /** Quién donó: vacío salvo para la administración. */
    public String getDonante() {
      return muestraDonante && donacion.getDonante() != null
          ? Vistas.nombreDonante(donacion.getDonante())
          : "";
    }

    public String getActualizada() {
      return Vistas.ultimoCambio(donacion).equals(LocalDateTime.MIN)
          ? ""
          : Vistas.FECHA_HORA.format(Vistas.ultimoCambio(donacion));
    }

    public boolean isEnCamino() {
      return donacion.estaEnTraslado();
    }

    public String getCamion() {
      return donacion.getIdCamion().orElse("");
    }

    public List<String> getFotos() {
      return donacion.getFotos().stream().filter(Vistas::esFotoMostrable).toList();
    }
  }
}
