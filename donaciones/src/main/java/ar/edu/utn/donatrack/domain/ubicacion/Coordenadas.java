package ar.edu.utn.donatrack.domain.ubicacion;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;
import javax.persistence.Column;
import javax.persistence.Embeddable;

/**
 * Un punto en el mapa (WGS84): latitud en [-90, 90] y longitud en [-180, 180], ambas finitas.
 *
 * <p>Es una clase y no un {@code record} porque Hibernate 5.6 no instancia records embebibles:
 * necesita un constructor sin argumentos y campos que pueda escribir. Los campos se llaman como las
 * columnas {@code latitud} y {@code longitud} de {@code EntidadBeneficiaria}; renombrarlos haría que
 * {@code hbm2ddl=update} creara columnas nuevas vacías.
 */
@Embeddable
public class Coordenadas {
  // nullable: sin esto Hibernate infiere NOT NULL por ser primitivos y rechaza una entidad sin
  // ubicación (coordenadas == null).
  @Column(nullable = true)
  private double latitud;

  @Column(nullable = true)
  private double longitud;

  /** Solo para JPA. */
  protected Coordenadas() {}

  public Coordenadas(double latitud, double longitud) {
    if (!Double.isFinite(latitud) || !Double.isFinite(longitud)) {
      throw new IllegalArgumentException("Coordenadas no finitas: " + latitud + ", " + longitud);
    }
    if (latitud < -90 || latitud > 90) {
      throw new IllegalArgumentException("Latitud fuera de rango [-90, 90]: " + latitud);
    }
    if (longitud < -180 || longitud > 180) {
      throw new IllegalArgumentException("Longitud fuera de rango [-180, 180]: " + longitud);
    }
    this.latitud = latitud;
    this.longitud = longitud;
  }

  // Accesores estilo record: Jackson no los detecta solo. Así el front recibe {latitud, longitud}.
  @JsonProperty
  public double latitud() {
    return latitud;
  }

  @JsonProperty
  public double longitud() {
    return longitud;
  }

  @Override
  public boolean equals(Object otro) {
    return otro instanceof Coordenadas c
        && Double.compare(latitud, c.latitud) == 0
        && Double.compare(longitud, c.longitud) == 0;
  }

  @Override
  public int hashCode() {
    return Objects.hash(latitud, longitud);
  }

  @Override
  public String toString() {
    return "Coordenadas[latitud=" + latitud + ", longitud=" + longitud + "]";
  }
}
