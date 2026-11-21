package ar.edu.utn.donatrack.schedules;

import ar.edu.utn.donatrack.app.ConfiguracionBase;
import ar.edu.utn.donatrack.domain.ubicacion.GeocodificadorNominatim;
import ar.edu.utn.donatrack.domain.ubicacion.UbicadorEntidades;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Punto de entrada de la ubicación de entidades en el mapa para un planificador externo.
 *
 * <p>Es un programa autónomo: geocodifica una tanda de entidades nuevas o con dirección cambiada y
 * termina. No corre dentro del proceso HTTP de donaciones; un planificador externo (por ejemplo, un
 * cronjob) lo invoca con la frecuencia que corresponda.
 */
public final class UbicacionEntidadesRunner {
  private static final Logger LOGGER = LoggerFactory.getLogger(UbicacionEntidadesRunner.class);
  // Nominatim no admite más de un pedido por segundo.
  private static final long PAUSA_ENTRE_PEDIDOS_MILLIS = 1100;

  public static void main(String[] args) {
    ConfiguracionBase.desdeEntorno();
    int ubicadas =
        new UbicadorEntidades(GeocodificadorNominatim.desdeEntorno(), PAUSA_ENTRE_PEDIDOS_MILLIS)
            .ubicarPendientes();
    LOGGER.info("Ubicación de entidades ejecutada: {} entidades ubicadas.", ubicadas);
  }
}
