package ar.edu.utn.donatrack.testsupport;

import ar.edu.utn.donatrack.app.DonaTrackServidor;
import ar.edu.utn.donatrack.app.ServiciosExternos;
import ar.edu.utn.donatrack.domain.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.domain.notificaciones.NotificadorPorCanal;
import ar.edu.utn.donatrack.domain.notificaciones.ResultadoEnvio;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import ar.edu.utn.donatrack.domain.ubicacion.Coordenadas;
import io.javalin.Javalin;
import java.time.Clock;
import java.util.Optional;

/**
 * Arranca la API de donaciones para las pruebas HTTP sin servicios externos: notificaciones
 * descartadas (las pruebas no deben contactar a Resend ni a Twilio), una flota en memoria en lugar
 * de logística y una geocodificación fija en lugar de Nominatim.
 */
public final class ApiDePrueba {
  /** Donde la geocodificación de prueba ubica cualquier dirección. */
  public static final Coordenadas UBICACION = new Coordenadas(-34.6037, -58.3816);

  private ApiDePrueba() {}

  public static Javalin crear() {
    return crear(Clock.systemUTC());
  }

  public static Javalin crear(Clock clock) {
    return crear(clock, patente -> Optional.empty());
  }

  public static Javalin crear(Clock clock, PosicionesCamiones posicionesCamiones) {
    return crear(clock, posicionesCamiones, new FlotaEnMemoria());
  }

  public static Javalin crear(
      Clock clock, PosicionesCamiones posicionesCamiones, FlotaEnMemoria flota) {
    return DonaTrackServidor.create(
        clock, notificacionesDescartadas(clock), externos(posicionesCamiones, flota));
  }

  /** Para las pruebas que observan las notificaciones enviadas. */
  public static Javalin crear(Clock clock, ServicioNotificaciones notificaciones) {
    return DonaTrackServidor.create(
        clock, notificaciones, externos(patente -> Optional.empty(), new FlotaEnMemoria()));
  }

  private static ServiciosExternos externos(
      PosicionesCamiones posicionesCamiones, FlotaEnMemoria flota) {
    return new ServiciosExternos(posicionesCamiones, flota, direccion -> Optional.of(UBICACION));
  }

  private static ServicioNotificaciones notificacionesDescartadas(Clock clock) {
    return new ServicioNotificaciones(
        new NotificadorPorCanal(
            (destinatario, asunto, mensaje) -> ResultadoEnvio.aceptado(),
            (destinatario, mensaje) -> ResultadoEnvio.aceptado(),
            (destinatario, mensaje) -> ResultadoEnvio.aceptado()),
        new BandejaNotificacionesRepository(clock));
  }
}
