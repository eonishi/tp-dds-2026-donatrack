package ar.edu.utn.donatrack.app;

import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.flota.FlotaLogisticaGraphql;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamionesGraphql;
import ar.edu.utn.donatrack.domain.ubicacion.Geocodificador;
import ar.edu.utn.donatrack.domain.ubicacion.GeocodificadorNominatim;

/**
 * Lo que donaciones consulta afuera: logística (posiciones y flota) y la geocodificación. Las
 * pruebas lo reemplazan por dobles para no depender de servicios externos.
 */
public record ServiciosExternos(
    PosicionesCamiones posiciones, FlotaLogistica flota, Geocodificador geocodificador) {

  public static ServiciosExternos desdeEntorno() {
    return new ServiciosExternos(
        PosicionesCamionesGraphql.desdeEntorno(),
        FlotaLogisticaGraphql.desdeEntorno(),
        GeocodificadorNominatim.desdeEntorno());
  }

  public ServiciosExternos conPosiciones(PosicionesCamiones otras) {
    return new ServiciosExternos(otras, flota, geocodificador);
  }
}
