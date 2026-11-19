package ar.edu.utn.donatrack.testsupport;

import ar.edu.utn.donatrack.domain.flota.Camion;
import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.flota.Ruta;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Logística de mentira para las vistas de camiones y rutas: guarda la flota, las rutas y la sesión
 * recibida, y rechaza iniciar o finalizar una ruta con los mismos mensajes que logística.
 */
public class FlotaEnMemoria implements FlotaLogistica {
  private final Map<String, Camion> camiones = new LinkedHashMap<>();
  private final Map<String, Ruta> rutas = new LinkedHashMap<>();
  private final List<String> sesiones = new ArrayList<>();

  @Override
  public List<Camion> camiones(String sesion) {
    sesiones.add(sesion);
    return List.copyOf(camiones.values());
  }

  @Override
  public Camion crear(String sesion, Camion camion) {
    sesiones.add(sesion);
    if (camiones.containsKey(camion.getPatente())) {
      throw new IllegalArgumentException(
          "Ya existe un camión con la patente " + camion.getPatente());
    }
    camiones.put(camion.getPatente(), camion);
    return camion;
  }

  @Override
  public Camion actualizar(String sesion, Camion camion) {
    sesiones.add(sesion);
    camiones.put(camion.getPatente(), camion);
    return camion;
  }

  @Override
  public boolean eliminar(String sesion, String patente) {
    sesiones.add(sesion);
    return camiones.remove(patente) != null;
  }

  @Override
  public List<Ruta> rutas(String sesion) {
    sesiones.add(sesion);
    return List.copyOf(rutas.values());
  }

  @Override
  public Ruta iniciarRuta(String sesion, String id) {
    sesiones.add(sesion);
    Ruta ruta = rutaExistente(id);
    if (ruta.isEnCurso()) {
      throw new IllegalArgumentException("la ruta ya está en curso");
    }
    return guardar(ruta, true);
  }

  @Override
  public Ruta finalizarRuta(String sesion, String id) {
    sesiones.add(sesion);
    Ruta ruta = rutaExistente(id);
    if (!ruta.isEnCurso()) {
      throw new IllegalArgumentException("la ruta no está en curso");
    }
    return guardar(ruta, false);
  }

  private Ruta rutaExistente(String id) {
    Ruta ruta = rutas.get(id);
    if (ruta == null) {
      throw new IllegalArgumentException("Ruta no encontrada");
    }
    return ruta;
  }

  private Ruta guardar(Ruta ruta, boolean enCurso) {
    Ruta nueva =
        new Ruta(
            ruta.getId(), ruta.getPatente(), enCurso, ruta.getDirecciones(), ruta.getDonaciones());
    rutas.put(nueva.getId(), nueva);
    return nueva;
  }

  /** Agrega una ruta como si logística ya la hubiera planificado. */
  public void agregarRuta(Ruta ruta) {
    rutas.put(ruta.getId(), ruta);
  }

  public Map<String, Ruta> rutasPlanificadas() {
    return rutas;
  }

  public Map<String, Camion> flota() {
    return camiones;
  }

  public List<String> sesiones() {
    return sesiones;
  }
}
