package ar.edu.utn.donatrack.domain.notificaciones;

import static ar.edu.utn.donatrack.testsupport.FabricaDePrueba.nuevaEntidad;
import static org.junit.jupiter.api.Assertions.*;

import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.donantes.Genero;
import ar.edu.utn.donatrack.domain.donantes.MedioDeContacto;
import ar.edu.utn.donatrack.domain.donantes.PersonaHumana;
import ar.edu.utn.donatrack.domain.donantes.TipoDocumento;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoAsignacion;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoAusenciaDonante;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoBienvenida;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoEntregaExitosa;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoEntregaNoSatisfactoria;
import ar.edu.utn.donatrack.domain.notificaciones.eventos.EventoInicioRuta;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Verifies that each {@code EventoNotificable} subclass generates notifications with the correct
 * messages and recipients.
 */
class EventoNotificableTest {

  private final PersonaHumana donante =
      new PersonaHumana(
          MedioDeContacto.correo("donante@test.com"),
          "Juan",
          "Perez",
          "12345678",
          TipoDocumento.DNI,
          Genero.MASCULINO,
          "Calle Falsa 123");

  private final EntidadBeneficiaria entidad = nuevaEntidad("Fundación Test");

  @Test
  void eventoBienvenida_generaNotificacion_paraElDonante() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    EventoBienvenida evento = new EventoBienvenida(donante);

    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertEquals(1, notificaciones.size());
    assertSame(donante, notificaciones.get(0).destinatario());
  }

  @Test
  void eventoEntregaExitosa_generaNotificaciones_conComprobante() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    entidad.agregarCorreo(MedioDeContacto.correo("otro@test.com"));
    LocalDateTime fecha = LocalDateTime.of(2026, 7, 10, 15, 0);
    EventoEntregaExitosa evento = new EventoEntregaExitosa(donante, entidad, fecha, "ABC123");

    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertFalse(notificaciones.isEmpty());
    for (Notificacion n : notificaciones) {
      assertTrue(n.mensaje().contains("2026-07-10T15:00:00"));
      assertTrue(n.mensaje().contains("ABC123"));
    }
  }

  @Test
  void eventoEntregaExitosa_formateaFechaConPrecisionDeterminista() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    LocalDateTime fecha = LocalDateTime.of(2026, 7, 10, 15, 4, 5, 987_654_321);

    List<Notificacion> notificaciones =
        new EventoEntregaExitosa(donante, entidad, fecha, "ABC123").generarNotificaciones();

    assertEquals(2, notificaciones.size());
    for (Notificacion notificacion : notificaciones) {
      assertTrue(notificacion.mensaje().contains("2026-07-10T15:04:05"));
      assertFalse(notificacion.mensaje().contains("987654321"));
    }
  }

  @Test
  void eventoEntregaExitosa_SinCamion_DebeLanzarNullPointerException() {
    LocalDateTime fecha = LocalDateTime.of(2026, 7, 10, 15, 0);

    assertThrows(
        NullPointerException.class, () -> new EventoEntregaExitosa(donante, entidad, fecha, null));
  }

  @Test
  void eventoAsignacion_generaNotificaciones_conLaRazonSocialParaElDonante() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    EventoAsignacion evento = new EventoAsignacion(donante, entidad);

    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertEquals(2, notificaciones.size());
  }

  @Test
  void eventoAsignacion_tieneComoDestinatariosAlDonanteYALaEntidad() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));

    List<Notificacion> notificaciones =
        new EventoAsignacion(donante, entidad).generarNotificaciones();

    assertEquals(2, notificaciones.size());
    assertSame(donante, notificaciones.get(0).destinatario());
    assertSame(entidad, notificaciones.get(1).destinatario());
  }

  @Test
  void eventoEntregaExitosa_entidadConVariosCorreos_generaUnaNotificacionPorDestinatario() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    entidad.agregarCorreo(MedioDeContacto.correo("otro@test.com"));
    LocalDateTime fecha = LocalDateTime.of(2026, 7, 10, 15, 0);

    List<Notificacion> notificaciones =
        new EventoEntregaExitosa(donante, entidad, fecha, "ABC123").generarNotificaciones();

    assertEquals(2, notificaciones.size());
    assertSame(entidad, notificaciones.get(1).destinatario());
  }

  @Test
  void eventoAusenciaDonante_generaNotificaciones_paraDonante() {
    EventoAusenciaDonante evento = new EventoAusenciaDonante(donante);

    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertFalse(notificaciones.isEmpty());
    for (Notificacion n : notificaciones) {
      assertTrue(n.mensaje().contains("20 días"));
    }
  }

  @Test
  void eventoEntregaNoSatisfactoria_generaNotificaciones_paraDonanteYEntidad() {
    entidad.agregarCorreo(MedioDeContacto.correo("entidad@test.com"));
    EventoEntregaNoSatisfactoria evento =
        new EventoEntregaNoSatisfactoria(donante, entidad, "Destino cerrado");

    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertEquals(2, notificaciones.size());
    for (Notificacion n : notificaciones) {
      assertTrue(n.mensaje().contains("Destino cerrado"));
    }
  }

  @Test
  void eventoInicioRuta_sinBaseConfigurada_usaElMapaPorDefecto() {
    String anterior = System.clearProperty(PROPIEDAD_TRACKING);
    try {
      assertCadaNotificacionContieneUnaVez(
          new EventoInicioRuta(List.of(donante, entidad), "AB123CD"),
          "https://mapa.donatrack.org/tracking/AB123CD");
    } finally {
      restaurarPropiedad(anterior);
    }
  }

  @Test
  void eventoInicioRuta_conBaseConfigurada_normalizaLaBarraFinal() {
    String anterior = System.setProperty(PROPIEDAD_TRACKING, "https://otro.mapa/t/");
    try {
      assertCadaNotificacionContieneUnaVez(
          new EventoInicioRuta(List.of(donante, entidad), "AB123CD"),
          "https://otro.mapa/t/AB123CD");
    } finally {
      restaurarPropiedad(anterior);
    }
  }

  @Test
  void eventoInicioRuta_conBaseSinBarraFinal_agregaLaBarra() {
    String anterior = System.setProperty(PROPIEDAD_TRACKING, "https://otro.mapa/t");
    try {
      assertCadaNotificacionContieneUnaVez(
          new EventoInicioRuta(List.of(donante, entidad), "AB123CD"),
          "https://otro.mapa/t/AB123CD");
    } finally {
      restaurarPropiedad(anterior);
    }
  }

  private static final String PROPIEDAD_TRACKING = "donatrack.tracking.url";

  private static void restaurarPropiedad(String anterior) {
    if (anterior == null) {
      System.clearProperty(PROPIEDAD_TRACKING);
    } else {
      System.setProperty(PROPIEDAD_TRACKING, anterior);
    }
  }

  private void assertCadaNotificacionContieneUnaVez(EventoInicioRuta evento, String url) {
    List<Notificacion> notificaciones = evento.generarNotificaciones();

    assertEquals(2, notificaciones.size());
    for (Notificacion n : notificaciones) {
      assertEquals(
          "La ruta de entrega ha comenzado. Seguí el recorrido en el mapa: " + url, n.mensaje());
      assertEquals(1, apariciones(n.mensaje(), url));
    }
  }

  private int apariciones(String texto, String buscado) {
    return (texto.length() - texto.replace(buscado, "").length()) / buscado.length();
  }
}
