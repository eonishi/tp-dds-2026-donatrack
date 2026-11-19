package ar.edu.utn.donatrack.domain.flota;

import java.util.List;

/**
 * Administración de camiones y rutas, que viven en logística. Cada operación viaja con la sesión de
 * la persona administradora: logística decide si tiene permiso, no donaciones.
 */
public interface FlotaLogistica {
  List<Camion> camiones(String sesion);

  Camion crear(String sesion, Camion camion);

  Camion actualizar(String sesion, Camion camion);

  boolean eliminar(String sesion, String patente);

  List<Ruta> rutas(String sesion);

  /** Pone la ruta en curso; logística avisa a donaciones que sus donaciones salen en traslado. */
  Ruta iniciarRuta(String sesion, String id);

  Ruta finalizarRuta(String sesion, String id);
}
