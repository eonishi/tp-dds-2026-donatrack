package ar.edu.utn.donatrack.web.necesidades;

import static ar.edu.utn.donatrack.web.soporte.Formularios.enumerado;

import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.beneficiarios.Necesidad;
import ar.edu.utn.donatrack.domain.beneficiarios.NecesidadRecurrente;
import ar.edu.utn.donatrack.domain.beneficiarios.TipoPeriodo;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.bienes.UnidadMedida;
import ar.edu.utn.donatrack.web.soporte.Formularios.DatoInvalido;
import io.javalin.http.Context;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * El formulario de una necesidad (tipo, periodo, categoría, qué, cantidad, unidad y descripción).
 * Lo usa {@code /necesidades} para la entidad y para la administración, así las dos validan lo
 * mismo: una necesidad que se repite exige elegir cada cuánto. No persiste nada: eso lo decide
 * quien lo llama.
 */
final class FormularioNecesidad {
  private static final List<String> CAMPOS =
      List.of("tipo", "periodo", "categoria", "subcategoria", "cantidad", "unidad", "descripcion");

  private final Categoria categoria;
  private final UnidadMedida unidad;
  private final String nombre;
  private final String descripcion;
  private final double cantidad;
  private final TipoPeriodo periodo;

  private FormularioNecesidad(
      Categoria categoria,
      UnidadMedida unidad,
      String nombre,
      String descripcion,
      double cantidad,
      TipoPeriodo periodo) {
    this.categoria = categoria;
    this.unidad = unidad;
    this.nombre = nombre;
    this.descripcion = descripcion;
    this.cantidad = cantidad;
    this.periodo = periodo;
  }

  /** Lo que la persona cargó, recortado, para validarlo y para volver a mostrarlo si hay error. */
  static Map<String, String> datos(Context ctx) {
    Map<String, String> datos = new HashMap<>();
    for (String campo : CAMPOS) {
      datos.put(campo, Optional.ofNullable(ctx.formParam(campo)).map(String::trim).orElse(""));
    }
    return datos;
  }

  /**
   * Valida lo cargado.
   *
   * @throws DatoInvalido con el mensaje para mostrar en el formulario
   */
  static FormularioNecesidad validar(Map<String, String> datos) {
    Categoria categoria = enumerado(Categoria.class, datos.get("categoria"), "la categoría");
    UnidadMedida unidad = enumerado(UnidadMedida.class, datos.get("unidad"), "la unidad");
    String nombre = obligatorio(datos.get("subcategoria"), "Indicá qué necesitás.");
    String descripcion = obligatorio(datos.get("descripcion"), "Agregá una descripción.");
    double cantidad = cantidad(datos.get("cantidad"));
    TipoPeriodo periodo =
        "RECURRENTE".equals(datos.get("tipo"))
            ? enumerado(TipoPeriodo.class, datos.get("periodo"), "cada cuánto")
            : null;
    return new FormularioNecesidad(categoria, unidad, nombre, descripcion, cantidad, periodo);
  }

  /** Suma la necesidad a la entidad, creando la subcategoría si hace falta. Va en transacción. */
  void agregarA(EntidadBeneficiaria entidad, SubcategoriasRepository subcategorias) {
    SubCategoria subcategoria = subcategorias.obtenerOrCrear(nombre, categoria, new HashMap<>());
    if (periodo != null) {
      NecesidadRecurrente necesidad =
          new NecesidadRecurrente(subcategoria, cantidad, unidad, descripcion);
      necesidad.setPeriodo(periodo);
      entidad.agregarNecesidadRecurrente(necesidad);
    } else {
      entidad.agregarNecesidadExtraordinaria(
          new Necesidad(subcategoria, cantidad, unidad, descripcion));
    }
  }

  private static double cantidad(String valor) {
    try {
      double cantidad = Double.parseDouble(valor.replace(',', '.'));
      if (!Double.isFinite(cantidad) || cantidad <= 0) {
        throw new DatoInvalido("La cantidad tiene que ser mayor a cero.");
      }
      return cantidad;
    } catch (NumberFormatException e) {
      throw new DatoInvalido("La cantidad tiene que ser un número.");
    }
  }

  private static String obligatorio(String valor, String mensaje) {
    if (valor == null || valor.isBlank()) {
      throw new DatoInvalido(mensaje);
    }
    return valor;
  }
}
