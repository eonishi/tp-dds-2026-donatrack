package ar.edu.utn.donatrack.logistica.domain.monitoreo;

import ar.edu.utn.donatrack.logistica.domain.flota.Camion;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Representa una lectura de posición recibida de un camión.
 *
 * <p>Data carrier inmutable que transporta la identidad del camión, las coordenadas, la velocidad
 * actual y un timestamp. El compact constructor rechaza argumentos {@code null}.
 *
 * @param camion el camión que reporta la posición (no nulo)
 * @param coordenadas dónde estaba el camión (no nulas)
 * @param velocidad la velocidad actual en km/h
 * @param timestamp la fecha y hora de la lectura (no nulo)
 */
public record LecturaPosicion(
    Camion camion, Coordenadas coordenadas, double velocidad, LocalDateTime timestamp) {

  public LecturaPosicion {
    Objects.requireNonNull(camion, "camion no debe ser nulo");
    Objects.requireNonNull(coordenadas, "coordenadas no deben ser nulas");
    Objects.requireNonNull(timestamp, "timestamp no debe ser nulo");
  }
}
