package ar.edu.utn.donatrack.web.donaciones;

import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.EstadoUso;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.bienes.UnidadMedida;
import ar.edu.utn.donatrack.domain.donantes.Donante;
import ar.edu.utn.donatrack.domain.donantes.DonantesRepository;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El formulario de carga de una donación con varios bienes, sin JavaScript.
 *
 * <p>Cada bien es una fila con campos indexados: {@code bienes[i].categoria}, {@code
 * .subcategoria}, {@code .cantidad}, {@code .unidad}, {@code .descripcion}, {@code .estadoDeUso} y
 * {@code .fechaVencimiento}; la persona donante va en {@code donanteId}. Los índices se leen en
 * orden y se renumeran desde 0, así que una fila con campos vacíos no corre a las demás (cosa que
 * sí pasaría con listas paralelas).
 *
 * <p>Las filas se agregan y se quitan volviendo a pedir el formulario: ver {@link #conFilaNueva()}
 * y {@link #sinFila(int)}. Guardar pasa por {@link #validar}, que no persiste nada.
 */
final class FormularioCarga {
  /** Tope de filas, para que un pedido armado a mano no infle la página. */
  static final int MAXIMO_BIENES = 50;

  private static final Pattern CAMPO = Pattern.compile("bienes\\[(\\d{1,4})\\]\\.(\\w+)");
  private static final List<String> CAMPOS =
      List.of(
          "categoria",
          "subcategoria",
          "cantidad",
          "unidad",
          "descripcion",
          "estadoDeUso",
          "fechaVencimiento");

  private final String donanteId;
  private final List<Fila> filas;

  private FormularioCarga(String donanteId, List<Fila> filas) {
    this.donanteId = donanteId;
    this.filas = filas.isEmpty() ? new ArrayList<>(List.of(new Fila())) : filas;
    renumerar();
  }

  /** El formulario vacío: sin donante y con una fila. */
  static FormularioCarga vacio() {
    return new FormularioCarga("", new ArrayList<>());
  }

  /** Lo que llegó en el {@code POST}, recortado y con las filas en el orden de sus índices. */
  static FormularioCarga de(Map<String, List<String>> parametros) {
    TreeMap<Integer, Fila> porIndice = new TreeMap<>();
    parametros.forEach(
        (nombre, valores) -> {
          Matcher campo = CAMPO.matcher(nombre);
          if (campo.matches() && CAMPOS.contains(campo.group(2))) {
            porIndice
                .computeIfAbsent(Integer.parseInt(campo.group(1)), i -> new Fila())
                .datos
                .put(campo.group(2), primero(valores));
          }
        });
    List<Fila> filas = new ArrayList<>(porIndice.values());
    return new FormularioCarga(
        primero(parametros.get("donanteId")),
        new ArrayList<>(filas.subList(0, Math.min(filas.size(), MAXIMO_BIENES))));
  }

  /** Suma una fila vacía al final (hasta {@link #MAXIMO_BIENES}). */
  FormularioCarga conFilaNueva() {
    if (filas.size() < MAXIMO_BIENES) {
      filas.add(new Fila());
    }
    renumerar();
    return this;
  }

  /** Quita la fila {@code indice}; si es la única o no existe, no cambia nada. */
  FormularioCarga sinFila(int indice) {
    if (filas.size() > 1 && indice >= 0 && indice < filas.size()) {
      filas.remove(indice);
    }
    renumerar();
    return this;
  }

  String donanteId() {
    return donanteId;
  }

  List<Fila> filas() {
    return filas;
  }

  /**
   * Valida la donante y cada fila. Marca en cada fila su error para mostrarlo ahí mismo.
   *
   * @throws CargaInvalida con un mensaje por problema, que nombra la fila ("Bien 2: ...")
   */
  Carga validar(DonantesRepository donantes, SubcategoriasRepository subcategorias) {
    List<String> errores = new ArrayList<>();
    Optional<Donante> donante = donante(donantes);
    if (donante.isEmpty()) {
      errores.add("Elegí la persona donante.");
    }
    // La categoría de cada nombre: la del catálogo o la de la primera fila que lo crea.
    Map<String, Categoria> categorias = new HashMap<>();
    List<BienCargado> bienes = new ArrayList<>();
    for (Fila fila : filas) {
      fila.error = "";
      try {
        bienes.add(fila.validar(subcategorias, categorias));
      } catch (IllegalArgumentException e) {
        fila.error = e.getMessage();
        errores.add("Bien " + (fila.indice + 1) + ": " + e.getMessage());
      }
    }
    if (!errores.isEmpty()) {
      throw new CargaInvalida(errores);
    }
    return new Carga(donante.orElseThrow(), bienes);
  }

  private Optional<Donante> donante(DonantesRepository donantes) {
    try {
      return donantes.findById(UUID.fromString(donanteId));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  private void renumerar() {
    for (int i = 0; i < filas.size(); i++) {
      filas.get(i).indice = i;
    }
  }

  private static String primero(List<String> valores) {
    return valores == null || valores.isEmpty() || valores.get(0) == null
        ? ""
        : valores.get(0).trim();
  }

  /** Lo que se puede guardar: la donante y los bienes ya validados. */
  record Carga(Donante donante, List<BienCargado> bienes) {
    /**
     * Los bienes del dominio, creando las subcategorías que falten. Va dentro de la transacción.
     */
    List<Bien> bienes(SubcategoriasRepository subcategorias) {
      Map<String, SubCategoria> cache = new HashMap<>();
      return bienes.stream()
          .map(
              b ->
                  new Bien(
                      b.descripcion(),
                      null,
                      b.cantidad(),
                      b.unidad(),
                      b.vence(),
                      b.estadoDeUso(),
                      subcategorias.obtenerOrCrear(b.nombre(), b.categoria(), cache)))
          .toList();
    }
  }

  record BienCargado(
      Categoria categoria,
      String nombre,
      double cantidad,
      UnidadMedida unidad,
      String descripcion,
      EstadoUso estadoDeUso,
      LocalDate vence) {}

  /** Uno o más datos del formulario que no se pueden aceptar. */
  static final class CargaInvalida extends RuntimeException {
    private final List<String> errores;

    CargaInvalida(List<String> errores) {
      super(String.join(" ", errores));
      this.errores = List.copyOf(errores);
    }

    List<String> errores() {
      return errores;
    }
  }

  /** Una fila del formulario: lo cargado y su error (getters para Handlebars). */
  public static final class Fila {
    private final Map<String, String> datos = new HashMap<>();
    private int indice;
    private String error = "";

    Fila() {
      CAMPOS.forEach(c -> datos.put(c, ""));
    }

    public int getIndice() {
      return indice;
    }

    public int getNumero() {
      return indice + 1;
    }

    public Map<String, String> getDatos() {
      return datos;
    }

    public String getError() {
      return error;
    }

    public List<Vistas.Opcion> getCategorias() {
      return Arrays.stream(Categoria.values())
          .map(c -> Vistas.opcion(c.name(), Formato.nombreCategoria(c), elegida("categoria", c)))
          .toList();
    }

    public List<Vistas.Opcion> getUnidades() {
      return Arrays.stream(UnidadMedida.values())
          .map(u -> Vistas.opcion(u.name(), nombre(u), elegida("unidad", u)))
          .toList();
    }

    public List<Vistas.Opcion> getEstadosDeUso() {
      return List.of(
          Vistas.opcion("NUEVO", "Nuevo", elegida("estadoDeUso", EstadoUso.NUEVO)),
          Vistas.opcion("USADO", "Usado", elegida("estadoDeUso", EstadoUso.USADO)));
    }

    private boolean elegida(String campo, Enum<?> valor) {
      return valor.name().equals(datos.get(campo));
    }

    private BienCargado validar(
        SubcategoriasRepository subcategorias, Map<String, Categoria> categorias) {
      Categoria categoria = enumerado(Categoria.class, "categoria", "elegí la categoría.");
      String nombre = obligatorio("subcategoria", "indicá qué es (la subcategoría).");
      double cantidad = cantidad();
      UnidadMedida unidad = enumerado(UnidadMedida.class, "unidad", "elegí la unidad.");
      String descripcion = obligatorio("descripcion", "agregá una descripción.");
      Categoria delCatalogo =
          categorias.computeIfAbsent(
              nombre,
              n ->
                  subcategorias
                      .buscarPorNombre(n)
                      .map(SubCategoria::getCategoria)
                      .orElse(categoria));
      if (delCatalogo != categoria) {
        throw new IllegalArgumentException(
            nombre + " está en el catálogo como " + Formato.nombreCategoria(delCatalogo) + ".");
      }
      if (categoria.requiereEstadoDeUso()) {
        EstadoUso estado = enumerado(EstadoUso.class, "estadoDeUso", "elegí si es nuevo o usado.");
        if (estado == EstadoUso.NO_APLICA) {
          throw new IllegalArgumentException("elegí si es nuevo o usado.");
        }
        return new BienCargado(categoria, nombre, cantidad, unidad, descripcion, estado, null);
      }
      // Un alimento no tiene estado de uso: se ignora lo que haya llegado.
      return new BienCargado(
          categoria, nombre, cantidad, unidad, descripcion, EstadoUso.NO_APLICA, vencimiento());
    }

    private LocalDate vencimiento() {
      String valor = obligatorio("fechaVencimiento", "indicá la fecha de vencimiento.");
      try {
        return LocalDate.parse(valor);
      } catch (DateTimeParseException e) {
        throw new IllegalArgumentException("la fecha de vencimiento no es válida.");
      }
    }

    private double cantidad() {
      try {
        double cantidad = Double.parseDouble(datos.get("cantidad").replace(',', '.'));
        if (!Double.isFinite(cantidad) || cantidad <= 0) {
          throw new IllegalArgumentException("la cantidad tiene que ser mayor a cero.");
        }
        return cantidad;
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("la cantidad tiene que ser un número.");
      }
    }

    private String obligatorio(String campo, String mensaje) {
      String valor = datos.get(campo);
      if (valor.isBlank()) {
        throw new IllegalArgumentException(mensaje);
      }
      return valor;
    }

    private <E extends Enum<E>> E enumerado(Class<E> tipo, String campo, String mensaje) {
      try {
        return Enum.valueOf(tipo, datos.get(campo));
      } catch (IllegalArgumentException e) {
        throw new IllegalArgumentException(mensaje, e);
      }
    }

    private static String nombre(UnidadMedida unidad) {
      return switch (unidad) {
        case KILOGRAMOS -> "Kilogramos";
        case UNIDADES -> "Unidades";
        case LITROS -> "Litros";
      };
    }
  }
}
