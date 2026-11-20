package ar.edu.utn.donatrack.domain.seguimiento;

import ar.edu.utn.donatrack.domain.ubicacion.Coordenadas;
import java.util.Objects;

/**
 * Última posición conocida de un camión, tal como la informa logística.
 *
 * @param patente patente del camión
 * @param coordenadas dónde estaba el camión
 * @param actualizadaEn fecha y hora de la lectura, en el formato ISO que devuelve logística
 */
public record PosicionCamion(String patente, Coordenadas coordenadas, String actualizadaEn) {
  public PosicionCamion {
    Objects.requireNonNull(coordenadas, "coordenadas");
  }
}
