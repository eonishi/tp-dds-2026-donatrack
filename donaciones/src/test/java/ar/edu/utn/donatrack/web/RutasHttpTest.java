package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.flota.Ruta;
import ar.edu.utn.donatrack.domain.seguimiento.LogisticaNoDisponibleException;
import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import ar.edu.utn.donatrack.testsupport.FlotaEnMemoria;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** /rutas reemplaza el panel de logística: lista, inicia y finaliza rutas desde el servidor. */
class RutasHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;

  private FlotaEnMemoria iniciar(FlotaEnMemoria flota) throws Exception {
    app = ApiDePrueba.crear(Clock.systemUTC(), patente -> Optional.empty(), flota).start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    admin = escenario.admin();
    return flota;
  }

  private FlotaEnMemoria conRutas() throws Exception {
    FlotaEnMemoria flota = new FlotaEnMemoria();
    flota.agregarRuta(
        new Ruta("r-1", "AB123CD", false, List.of("Calle Falsa 123", "Av. Siempreviva 742"), 3));
    flota.agregarRuta(new Ruta("r-2", "XY987ZW", true, List.of("Mitre 500"), 1));
    return iniciar(flota);
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void listaLasRutasConSuEstadoYLasAccionesQueCorresponden() throws Exception {
    conRutas();

    HttpResponse<String> response = escenario.get("/rutas", admin);

    assertEquals(200, response.statusCode());
    String body = response.body();
    assertTrue(body.contains("AB123CD"), body);
    assertTrue(body.contains("Calle Falsa 123"), body);
    assertTrue(body.contains("Av. Siempreviva 742"), body);
    assertTrue(body.contains("3 donaciones"), body);
    assertTrue(body.contains("1 donación"), body);
    assertTrue(body.contains("Planificada"), body);
    assertTrue(body.contains("En curso"), body);
    assertTrue(body.contains("action=\"/rutas/r-1/inicio\""), "la planificada se inicia");
    assertFalse(body.contains("action=\"/rutas/r-1/fin\""), "la planificada no se finaliza");
    assertTrue(body.contains("action=\"/rutas/r-2/fin\""), "la en curso se finaliza");
    assertFalse(body.contains("action=\"/rutas/r-2/inicio\""), "la en curso no se inicia");
    assertFalse(body.contains("/api/v1"), "la vista no llama a la API");
    assertFalse(body.contains("panel.js"), "la vista no usa el panel");
  }

  @Test
  void iniciarYFinalizarUsanLaSesionDeLaAdministracionYAvisan() throws Exception {
    FlotaEnMemoria flota = conRutas();

    HttpResponse<String> inicio = escenario.formulario("/rutas/r-1/inicio", Map.of(), admin);
    assertEquals(302, inicio.statusCode());
    assertEquals("/rutas?ok=iniciada", inicio.headers().firstValue("Location").orElse(""));
    assertTrue(flota.rutasPlanificadas().get("r-1").isEnCurso());
    String token = admin.substring("access_token=".length());
    assertFalse(token.isEmpty());
    assertTrue(flota.sesiones().contains(token), "viaja la sesión de la administración");
    assertTrue(escenario.get("/rutas?ok=iniciada", admin).body().contains("Iniciamos la ruta"));

    HttpResponse<String> fin = escenario.formulario("/rutas/r-1/fin", Map.of(), admin);
    assertEquals(302, fin.statusCode());
    assertEquals("/rutas?ok=finalizada", fin.headers().firstValue("Location").orElse(""));
    assertFalse(flota.rutasPlanificadas().get("r-1").isEnCurso());
    assertTrue(escenario.get("/rutas?ok=finalizada", admin).body().contains("Finalizamos la ruta"));
  }

  @Test
  void unErrorDeNegocioSeMuestraSinCambiarLasRutas() throws Exception {
    FlotaEnMemoria flota = conRutas();

    HttpResponse<String> yaEnCurso = escenario.formulario("/rutas/r-2/inicio", Map.of(), admin);
    assertEquals(400, yaEnCurso.statusCode());
    assertTrue(yaEnCurso.body().contains("la ruta ya está en curso"), yaEnCurso.body());
    assertTrue(yaEnCurso.body().contains("AB123CD"), "re-renderiza la lista");

    HttpResponse<String> sinIniciar = escenario.formulario("/rutas/r-1/fin", Map.of(), admin);
    assertEquals(400, sinIniciar.statusCode());
    assertTrue(sinIniciar.body().contains("la ruta no está en curso"));

    HttpResponse<String> inexistente = escenario.formulario("/rutas/r-9/inicio", Map.of(), admin);
    assertEquals(400, inexistente.statusCode());
    assertTrue(inexistente.body().contains("Ruta no encontrada"));

    assertFalse(flota.rutasPlanificadas().get("r-1").isEnCurso());
    assertTrue(flota.rutasPlanificadas().get("r-2").isEnCurso());
    assertEquals(2, flota.rutasPlanificadas().size());
  }

  @Test
  void siLogisticaNoRespondeSeMuestraElErrorSinRomperLaPagina() throws Exception {
    iniciar(new FlotaCaida());

    HttpResponse<String> lista = escenario.get("/rutas", admin);
    assertEquals(200, lista.statusCode());
    assertTrue(lista.body().contains("No pudimos consultar las rutas a logística"), lista.body());

    HttpResponse<String> inicio = escenario.formulario("/rutas/r-1/inicio", Map.of(), admin);
    assertEquals(400, inicio.statusCode());
    assertTrue(inicio.body().contains("logística no responde"), inicio.body());

    HttpResponse<String> fin = escenario.formulario("/rutas/r-1/fin", Map.of(), admin);
    assertEquals(400, fin.statusCode());
    assertTrue(fin.body().contains("logística no responde"));
  }

  @Test
  void soloLaAdministracionOperaLasRutas() throws Exception {
    FlotaEnMemoria flota = conRutas();
    UUID donante = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    long entidad = escenario.crearEntidad("Comedor Los Pibes");
    String sofia = escenario.sesionDeDonante(donante, "sofia@example.org");
    String comedor = escenario.sesionDeEntidad(entidad, "comedor@example.org");

    for (String cookie : List.of(sofia, comedor)) {
      assertEquals(403, escenario.get("/rutas", cookie).statusCode());
      assertEquals(403, escenario.formulario("/rutas/r-1/inicio", Map.of(), cookie).statusCode());
      assertEquals(403, escenario.formulario("/rutas/r-2/fin", Map.of(), cookie).statusCode());
    }
    assertFalse(flota.rutasPlanificadas().get("r-1").isEnCurso());
    assertTrue(flota.rutasPlanificadas().get("r-2").isEnCurso());
  }

  @Test
  void elPanelDeLogisticaYaNoExiste() throws Exception {
    conRutas();

    assertEquals(404, escenario.get("/logistica", admin).statusCode());
  }

  /** Logística caída: toda consulta u operación de rutas falla. */
  private static final class FlotaCaida extends FlotaEnMemoria {
    @Override
    public List<Ruta> rutas(String sesion) {
      throw new LogisticaNoDisponibleException("logística no responde");
    }

    @Override
    public Ruta iniciarRuta(String sesion, String id) {
      throw new LogisticaNoDisponibleException("logística no responde");
    }

    @Override
    public Ruta finalizarRuta(String sesion, String id) {
      throw new LogisticaNoDisponibleException("logística no responde");
    }
  }
}
