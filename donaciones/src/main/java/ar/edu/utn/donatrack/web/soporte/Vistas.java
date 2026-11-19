package ar.edu.utn.donatrack.web.soporte;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.security.ControlDeAcceso;
import ar.edu.utn.donatrack.security.Usuario;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Ayudas de request para los controllers de vistas: sesión, modelo base, avisos y paginado. */
public final class Vistas {
  private Vistas() {}

  /**
   * La persona con sesión. Los permisos ya los verificó {@link ControlDeAcceso} con los roles que
   * declara la ruta, así que acá solo se la toma del request.
   */
  public static Usuario usuario(Context ctx) {
    return ControlDeAcceso.usuarioObligatorio(ctx);
  }

  /**
   * Dirección absoluta de {@code ruta} para los enlaces que salen por correo o mensaje. Usa
   * DONATRACK_WEB_ORIGIN si está definida (detrás de un proxy el host del pedido no sirve).
   */
  public static String urlPublica(Context ctx, String ruta) {
    String origen = System.getenv("DONATRACK_WEB_ORIGIN");
    String base = origen == null || origen.isBlank() ? ctx.scheme() + "://" + ctx.host() : origen;
    return base.replaceAll("/+$", "") + ruta;
  }

  /**
   * Pagina un listado con búsqueda: deja en el modelo lo que muestra el partial {@code paginacion}
   * (búsqueda, total, página actual y enlaces a la anterior y la siguiente) y devuelve desde qué
   * fila traer. Una página pedida inválida o fuera de rango se corrige a la más cercana.
   */
  public static int paginar(
      Map<String, Object> modelo,
      String ruta,
      String busqueda,
      long total,
      String paginaPedida,
      int porPagina) {
    int paginas = (int) Math.max(1, (total + porPagina - 1) / porPagina);
    int pagina = Math.min(paginas, Math.max(1, numero(paginaPedida)));
    modelo.put("q", busqueda);
    modelo.put("total", total);
    modelo.put("pagina", pagina);
    modelo.put("paginas", paginas);
    String enlace = ruta + "?q=" + URLEncoder.encode(busqueda, StandardCharsets.UTF_8) + "&pagina=";
    if (pagina > 1) {
      modelo.put("anterior", enlace + (pagina - 1));
    }
    if (pagina < paginas) {
      modelo.put("siguiente", enlace + (pagina + 1));
    }
    return (pagina - 1) * porPagina;
  }

  private static int numero(String valor) {
    try {
      return valor == null ? 1 : Integer.parseInt(valor.trim());
    } catch (NumberFormatException e) {
      return 1;
    }
  }

  public static Map<String, Object> modelo(Usuario usuario) {
    Map<String, Object> modelo = new HashMap<>();
    modelo.put("usuario", usuario);
    return modelo;
  }

  /** Deja en el modelo el aviso que corresponde al {@code ?ok=} del redirect, si hay uno. */
  public static void aviso(Context ctx, Map<String, String> avisos, Map<String, Object> modelo) {
    Optional.ofNullable(ctx.queryParam("ok"))
        .map(avisos::get)
        .ifPresent(aviso -> modelo.put("flash", aviso));
  }

  /** La donación del {@code {id}} de la ruta; 404 si el id no es válido o no existe. */
  public static Donacion donacionDeRuta(Context ctx, DonacionesRepository donaciones) {
    try {
      return donaciones
          .findById(UUID.fromString(ctx.pathParam("id")))
          .orElseThrow(NotFoundResponse::new);
    } catch (IllegalArgumentException e) {
      throw new NotFoundResponse();
    }
  }

  public static Opcion opcion(String valor, String texto, boolean elegida) {
    return new Opcion(valor, texto, elegida);
  }

  /** Una opción de un select (getters para Handlebars). */
  public static final class Opcion {
    private final String valor;
    private final String texto;
    private final boolean elegida;

    public Opcion(String valor, String texto, boolean elegida) {
      this.valor = valor;
      this.texto = texto;
      this.elegida = elegida;
    }

    public String getValor() {
      return valor;
    }

    public String getTexto() {
      return texto;
    }

    public boolean isElegida() {
      return elegida;
    }
  }
}
