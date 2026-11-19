package ar.edu.utn.donatrack.web.soporte;

import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.domain.donaciones.HistorialEstado;
import ar.edu.utn.donatrack.domain.donantes.Donante;
import ar.edu.utn.donatrack.domain.donantes.PersonaHumana;
import ar.edu.utn.donatrack.domain.donantes.PersonajeJuridica;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Cómo se muestran en las vistas los datos del dominio: fechas, estados, bienes y nombres. */
public final class Formato {
  public static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
  public static final DateTimeFormatter FECHA_HORA =
      DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

  private Formato() {}

  /** "3 kilogramos de Arroz". */
  public static String describir(Bien bien) {
    double cantidad = bien.getCantidad();
    String numero =
        cantidad == Math.rint(cantidad)
            ? String.valueOf((long) cantidad)
            : String.valueOf(cantidad);
    return numero
        + " "
        + bien.getUnidad().name().toLowerCase().replace('_', ' ')
        + " de "
        + bien.getSubcategoria().getNombre();
  }

  /** Nombre y apellido de la persona humana, o razón social de la jurídica. */
  public static String nombreDonante(Donante donante) {
    if (donante instanceof PersonajeJuridica juridica) {
      return juridica.getRazonSocial();
    }
    if (donante instanceof PersonaHumana humana) {
      return (humana.getNombre() + " " + Optional.ofNullable(humana.getApellido()).orElse(""))
          .trim();
    }
    return "";
  }

  public static List<String> bienes(Donacion donacion) {
    return donacion.getBienes().stream().map(Formato::describir).toList();
  }

  /** Último cambio de estado, para ordenar de lo más reciente a lo más viejo. */
  public static LocalDateTime ultimoCambio(Donacion donacion) {
    return donacion.getHistorialEstado().stream()
        .map(HistorialEstado::getFecha)
        .max(Comparator.naturalOrder())
        .orElse(LocalDateTime.MIN);
  }

  /** Nombre legible de un estado, para chips y filtros. */
  public static String nombre(EstadoDonacion estado) {
    return switch (estado) {
      case EN_DEPOSITO -> "En depósito";
      case ASIGNACION_REALIZADA -> "Asignada";
      case LISTA_PARA_ENTREGAR -> "Lista para entregar";
      case EN_TRASLADO -> "En camino";
      case ENTREGADA -> "Entregada";
      case ENTREGA_FALLIDA -> "Entrega con problemas";
      case VENCIDA -> "Vencida";
    };
  }

  /**
   * Solo URLs que la vista puede mostrar en un {@code <img>} sin riesgo: http(s) o las fotos
   * locales que sirve el propio sistema.
   */
  public static boolean esFotoMostrable(String url) {
    return url != null && (url.matches("(?i)^https?://.+") || url.matches("^/fotos/[a-z0-9.-]+$"));
  }

  public static String nombreCategoria(Categoria categoria) {
    return switch (categoria) {
      case ALIMENTO -> "Alimentos";
      case VESTIMENTA -> "Vestimenta";
      case MOBILIARIO -> "Mobiliario";
    };
  }

  /** Color del chip de cada estado (clases de Bootstrap). */
  public static String clase(EstadoDonacion estado) {
    return switch (estado) {
      case ENTREGADA -> "text-bg-success";
      case EN_TRASLADO -> "text-bg-primary";
      case ENTREGA_FALLIDA, VENCIDA -> "text-bg-danger";
      case ASIGNACION_REALIZADA, LISTA_PARA_ENTREGAR -> "text-bg-info";
      case EN_DEPOSITO -> "text-bg-secondary";
    };
  }
}
