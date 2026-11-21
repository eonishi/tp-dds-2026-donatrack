package ar.edu.utn.donatrack.app;

import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.flota.FlotaLogisticaGraphql;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamionesGraphql;

/**
 * Lo que el proceso HTTP de donaciones consulta afuera: logística (posiciones y flota). Las pruebas
 * lo reemplazan por dobles para no depender de servicios externos.
 */
public record ServiciosExternos(PosicionesCamiones posiciones, FlotaLogistica flota) {

  public static ServiciosExternos desdeEntorno() {
    return new ServiciosExternos(
        PosicionesCamionesGraphql.desdeEntorno(), FlotaLogisticaGraphql.desdeEntorno());
  }
}
