package ar.edu.utn.donatrack.logistica.domain.monitoreo;

/**
 * Un punto en el mapa (WGS84): latitud en [-90, 90] y longitud en [-180, 180], ambas finitas.
 *
 * <p>Value object inmutable. Cada servicio tiene su propio tipo (no se comparten clases entre
 * servicios); este mantiene las mismas invariantes y mensajes que {@code Coordenadas} de
 * donaciones.
 *
 * @param latitud latitud en grados decimales
 * @param longitud longitud en grados decimales
 */
public record Coordenadas(double latitud, double longitud) {

  public Coordenadas {
    if (!Double.isFinite(latitud) || !Double.isFinite(longitud)) {
      throw new IllegalArgumentException("Coordenadas no finitas: " + latitud + ", " + longitud);
    }
    if (latitud < -90 || latitud > 90) {
      throw new IllegalArgumentException("Latitud fuera de rango [-90, 90]: " + latitud);
    }
    if (longitud < -180 || longitud > 180) {
      throw new IllegalArgumentException("Longitud fuera de rango [-180, 180]: " + longitud);
    }
  }
}
