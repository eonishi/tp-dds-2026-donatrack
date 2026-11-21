package ar.edu.utn.donatrack.domain.ubicacion;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Completa la ubicación de las entidades a partir de su dirección.
 *
 * <p>No corre en el alta sino en pasadas que dispara un planificador externo (ver {@code
 * UbicacionEntidadesRunner}), para que registrarse no dependa de un servicio externo y para
 * respetar el límite de Nominatim (como mucho un pedido por segundo): una entidad nueva aparece en
 * los mapas en la pasada siguiente.
 */
public class UbicadorEntidades implements WithSimplePersistenceUnit {
  private static final Logger LOGGER = LoggerFactory.getLogger(UbicadorEntidades.class);

  private final BeneficiariosRepository entidades;
  private final Geocodificador geocodificador;
  private final long pausaMillis;

  /**
   * Arma el ubicador.
   *
   * @param entidades de dónde salen las entidades pendientes de ubicar
   * @param geocodificador convierte una dirección en coordenadas
   * @param pausaMillis espera entre un pedido al geocodificador y el siguiente
   */
  public UbicadorEntidades(
      BeneficiariosRepository entidades, Geocodificador geocodificador, long pausaMillis) {
    this.entidades = entidades;
    this.geocodificador = geocodificador;
    this.pausaMillis = pausaMillis;
  }

  /** Ubica todas las entidades pendientes, con una pausa entre cada pedido al geocodificador. */
  public void ubicarPendientes() {
    entityManager().clear();
    for (EntidadBeneficiaria entidad : entidades.pendientesDeUbicar()) {
      Optional<Coordenadas> coordenadas;
      try {
        coordenadas = geocodificador.ubicar(entidad.getDireccion());
      } catch (GeocodificacionNoDisponibleException e) {
        LOGGER.warn("Geocodificación no disponible; se reintenta en la próxima", e);
        return;
      }
      withTransaction(
          () -> coordenadas.ifPresentOrElse(entidad::ubicar, entidad::marcarSinUbicacion));
      pausar();
    }
  }

  private void pausar() {
    if (pausaMillis <= 0) {
      return;
    }
    try {
      Thread.sleep(pausaMillis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
