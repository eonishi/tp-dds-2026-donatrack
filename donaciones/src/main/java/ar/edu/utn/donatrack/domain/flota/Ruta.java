package ar.edu.utn.donatrack.domain.flota;

import java.util.List;

/** Una ruta de reparto tal como la informa logística (getters para Handlebars). */
public final class Ruta {
  private final String id;
  private final String patente;
  private final boolean enCurso;
  private final List<String> direcciones;
  private final int donaciones;

  public Ruta(
      String id, String patente, boolean enCurso, List<String> direcciones, int donaciones) {
    this.id = id;
    this.patente = patente;
    this.enCurso = enCurso;
    this.direcciones = List.copyOf(direcciones);
    this.donaciones = donaciones;
  }

  public String getId() {
    return id;
  }

  /** Patente del camión que hace la ruta. */
  public String getPatente() {
    return patente;
  }

  public boolean isEnCurso() {
    return enCurso;
  }

  /** Direcciones de los destinos, en el orden de la ruta. */
  public List<String> getDirecciones() {
    return direcciones;
  }

  /** Cantidad de donaciones que lleva entre todos sus destinos. */
  public int getDonaciones() {
    return donaciones;
  }
}
