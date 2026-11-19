package ar.edu.utn.donatrack.web.necesidades;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.beneficiarios.Necesidad;
import ar.edu.utn.donatrack.domain.beneficiarios.NecesidadRecurrente;
import ar.edu.utn.donatrack.domain.beneficiarios.TipoPeriodo;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.bienes.UnidadMedida;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Formularios.DatoInvalido;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import io.javalin.security.RouteRole;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Las necesidades de las entidades beneficiarias, en una sola ruta {@code /necesidades}. El alcance
 * sale de la sesión ({@link AlcanceNecesidades}): la entidad ve y carga las suyas; la
 * administración elige la entidad. Las acciones vuelven a verificar de quién es cada necesidad.
 */
public class NecesidadesController implements WithSimplePersistenceUnit {
  private static final RouteRole[] ENTIDAD_O_ADMIN = {Role.BENEFICIARIO, Role.ADMIN};
  private static final Map<String, String> AVISOS =
      Map.of(
          "agregada", "Agregamos la necesidad. La vamos a tener en cuenta al asignar donaciones.",
          "eliminada", "Eliminamos la necesidad.");

  private final AlcanceNecesidades.PorRol alcances;
  private final BeneficiariosRepository entidades;
  private final SubcategoriasRepository subcategorias;

  public NecesidadesController(
      BeneficiariosRepository entidades, SubcategoriasRepository subcategorias) {
    this.alcances = new AlcanceNecesidades.PorRol(entidades);
    this.entidades = entidades;
    this.subcategorias = subcategorias;
  }

  public void routes() {
    get("/necesidades", this::necesidades, ENTIDAD_O_ADMIN);
    post("/necesidades", this::agregar, ENTIDAD_O_ADMIN);
    post("/necesidades/{id}/eliminar", this::eliminar, ENTIDAD_O_ADMIN);
  }

  private void necesidades(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceNecesidades alcance = alcances.de(usuario);
    EntidadBeneficiaria entidad = alcance.entidad(ctx.queryParam("entidad")).orElse(null);
    Map<String, Object> modelo = modelo(usuario, alcance, entidad, Map.of());
    Optional.ofNullable(ctx.queryParam("ok"))
        .map(AVISOS::get)
        .ifPresent(aviso -> modelo.put("flash", aviso));
    ctx.render("necesidades", modelo);
  }

  private void agregar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    AlcanceNecesidades alcance = alcances.de(usuario);
    Optional<EntidadBeneficiaria> elegida = alcance.entidad(ctx.formParam("entidadId"));
    Map<String, String> datos = FormularioNecesidad.datos(ctx);
    EntidadBeneficiaria entidad;
    try {
      EntidadBeneficiaria destino =
          elegida.orElseThrow(() -> new DatoInvalido("Elegí la entidad."));
      FormularioNecesidad necesidad = FormularioNecesidad.validar(datos);
      withTransaction(
          () -> {
            necesidad.agregarA(destino, subcategorias);
            entidades.save(destino);
          });
      entidad = destino;
    } catch (DatoInvalido | IllegalArgumentException | IllegalStateException e) {
      Map<String, Object> modelo = modelo(usuario, alcance, elegida.orElse(null), datos);
      modelo.put("error", e.getMessage());
      ctx.status(400).render("necesidades", modelo);
      return;
    }
    ctx.redirect(alcance.destino(entidad, "agregada"));
  }

  private void eliminar(Context ctx) {
    AlcanceNecesidades alcance = alcances.de(Vistas.usuario(ctx));
    EntidadBeneficiaria entidad =
        alcance.entidad(ctx.formParam("entidadId")).orElseThrow(NotFoundResponse::new);
    UUID id;
    try {
      id = UUID.fromString(ctx.pathParam("id"));
    } catch (IllegalArgumentException e) {
      throw new NotFoundResponse();
    }
    // Una necesidad de otra entidad da 404, para no revelar que existe.
    if (entidad.buscarNecesidad(id).isEmpty()) {
      throw new NotFoundResponse();
    }
    withTransaction(() -> entidad.eliminarNecesidad(id));
    ctx.redirect(alcance.destino(entidad, "eliminada"));
  }

  private Map<String, Object> modelo(
      Usuario usuario,
      AlcanceNecesidades alcance,
      EntidadBeneficiaria entidad,
      Map<String, String> datos) {
    Map<String, Object> modelo = Vistas.modelo(usuario);
    modelo.put("eligeEntidad", alcance.eligeEntidad());
    modelo.put("entidades", alcance.entidades(entidad));
    if (entidad != null) {
      modelo.put("entidad", entidad.getRazonSocial());
      modelo.put("entidadId", entidad.getId());
      modelo.put(
          "necesidades",
          Stream.concat(
                  entidad.getNecesidadesExtraordinarias().stream(),
                  entidad.getNecesidadesRecurrentes().stream())
              .map(NecesidadVista::new)
              .toList());
    }
    modelo.put("datos", datos);
    modelo.put(
        "categorias",
        Arrays.stream(Categoria.values())
            .map(
                c ->
                    Vistas.opcion(
                        c.name(),
                        Formato.nombreCategoria(c),
                        c.name().equals(datos.get("categoria"))))
            .toList());
    modelo.put(
        "unidades",
        Arrays.stream(UnidadMedida.values())
            .map(
                u ->
                    Vistas.opcion(
                        u.name(), u.name().toLowerCase(), u.name().equals(datos.get("unidad"))))
            .toList());
    modelo.put(
        "sugerencias",
        subcategorias.getSubcategorias().stream()
            .map(SubCategoria::getNombre)
            .distinct()
            .sorted()
            .toList());
    modelo.put("recurrente", "RECURRENTE".equals(datos.get("tipo")));
    modelo.put("mensual", "MENSUAL".equals(datos.get("periodo")));
    return modelo;
  }

  /** Una necesidad en la lista de la entidad (getters para Handlebars). */
  public static final class NecesidadVista {
    private final Necesidad necesidad;

    NecesidadVista(Necesidad necesidad) {
      this.necesidad = necesidad;
    }

    public String getId() {
      return necesidad.getId().toString();
    }

    public String getQue() {
      return necesidad.getSubcategoria().getNombre();
    }

    public String getCategoria() {
      return Formato.nombreCategoria(necesidad.getSubcategoria().getCategoria());
    }

    public String getDescripcion() {
      return necesidad.getDescripcion();
    }

    public String getProgreso() {
      return numero(necesidad.getCantidadRecibida())
          + " de "
          + numero(necesidad.getCantidadObjetivo())
          + " "
          + necesidad.getUnidad().name().toLowerCase();
    }

    public long getPorcentaje() {
      return Math.min(
          100, Math.round(100 * necesidad.getCantidadRecibida() / necesidad.getCantidadObjetivo()));
    }

    public boolean isSatisfecha() {
      return necesidad.estaSatisfecha();
    }

    public String getTipo() {
      if (necesidad instanceof NecesidadRecurrente recurrente) {
        return recurrente.getPeriodo() == TipoPeriodo.MENSUAL
            ? "Todos los meses"
            : "Todas las semanas";
      }
      return "Por única vez";
    }

    private static String numero(double valor) {
      return valor == Math.rint(valor) ? String.valueOf((long) valor) : String.valueOf(valor);
    }
  }
}
