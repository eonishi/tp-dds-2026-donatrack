package ar.edu.utn.donatrack.web.donaciones;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.donaciones.CargaDonacion;
import ar.edu.utn.donatrack.domain.donantes.DonantesRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.web.RutasWeb;
import ar.edu.utn.donatrack.web.donaciones.FormularioCarga.Carga;
import ar.edu.utn.donatrack.web.donaciones.FormularioCarga.CargaInvalida;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * La administración carga una donación con varios bienes ({@code GET /donaciones/nueva} y {@code
 * POST /donaciones}), sin JavaScript (D2, opción A).
 *
 * <p>Todos los botones del formulario mandan lo cargado con un {@code accion}:
 *
 * <ul>
 *   <li>{@code agregar-bien}: vuelve el formulario con una fila más;
 *   <li>{@code quitar-bien:i}: vuelve el formulario sin la fila {@code i} (el botón "Quitar" de
 *       cada fila lleva su índice en el mismo valor, porque un botón solo manda su par
 *       nombre=valor);
 *   <li>{@code guardar}: valida todo y crea las donaciones con {@link CargaDonacion}, que separa
 *       los bienes por subcategoría, vencimiento y estado. Si sale bien redirige a {@code
 *       /donaciones?ok=carga} (siempre al listado: una carga puede dar varias donaciones); si no,
 *       400 con los errores por fila y lo cargado, sin guardar nada.
 * </ul>
 *
 * <p>Sus rutas se registran antes que {@code /donaciones/{id}} (ver {@link RutasWeb}), para que
 * {@code nueva} no se tome como un id.
 */
public class CargaDonacionesController implements WithSimplePersistenceUnit {
  private final DonantesRepository donantes;
  private final SubcategoriasRepository subcategorias;
  private final CargaDonacion carga;

  public CargaDonacionesController(
      DonantesRepository donantes, SubcategoriasRepository subcategorias, CargaDonacion carga) {
    this.donantes = donantes;
    this.subcategorias = subcategorias;
    this.carga = carga;
  }

  public void routes() {
    get("/donaciones/nueva", this::nueva, Role.ADMIN);
    post("/donaciones", this::enviar, Role.ADMIN);
  }

  private void nueva(Context ctx) {
    ctx.render("donacion-nueva", modelo(ctx, FormularioCarga.vacio()));
  }

  private void enviar(Context ctx) {
    FormularioCarga formulario = FormularioCarga.de(ctx.formParamMap());
    String accion = String.valueOf(ctx.formParam("accion"));
    if (accion.equals("agregar-bien")) {
      ctx.render("donacion-nueva", modelo(ctx, formulario.conFilaNueva()));
    } else if (accion.startsWith("quitar-bien:")) {
      ctx.render("donacion-nueva", modelo(ctx, formulario.sinFila(indice(accion))));
    } else if (accion.equals("guardar")) {
      guardar(ctx, formulario);
    } else {
      ctx.render("donacion-nueva", modelo(ctx, formulario));
    }
  }

  private void guardar(Context ctx, FormularioCarga formulario) {
    try {
      Carga validada = formulario.validar(donantes, subcategorias);
      withTransaction(
          () -> {
            carga.cargarDonacion(validada.donante(), validada.bienes(subcategorias));
          });
    } catch (CargaInvalida e) {
      Map<String, Object> modelo = modelo(ctx, formulario);
      modelo.put("errores", e.errores());
      ctx.status(400).render("donacion-nueva", modelo);
      return;
    }
    ctx.redirect("/donaciones?ok=carga");
  }

  private static int indice(String accion) {
    try {
      return Integer.parseInt(accion.substring("quitar-bien:".length()));
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  private Map<String, Object> modelo(Context ctx, FormularioCarga formulario) {
    Map<String, Object> modelo = Vistas.modelo(Vistas.usuario(ctx));
    modelo.put(
        "donantes",
        donantes.getDonantes().stream()
            .map(
                d ->
                    Vistas.opcion(
                        d.getId().toString(),
                        Formato.nombreDonante(d),
                        d.getId().toString().equals(formulario.donanteId())))
            .sorted(Comparator.comparing(Vistas.Opcion::getTexto, String.CASE_INSENSITIVE_ORDER))
            .toList());
    modelo.put("filas", formulario.filas());
    modelo.put("variasFilas", formulario.filas().size() > 1);
    modelo.put("puedeAgregar", formulario.filas().size() < FormularioCarga.MAXIMO_BIENES);
    modelo.put("sugerencias", sugerencias());
    return modelo;
  }

  private List<String> sugerencias() {
    return subcategorias.getSubcategorias().stream()
        .map(SubCategoria::getNombre)
        .distinct()
        .sorted(String.CASE_INSENSITIVE_ORDER)
        .toList();
  }
}
