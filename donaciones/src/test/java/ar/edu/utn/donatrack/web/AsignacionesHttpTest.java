package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** /asignaciones absorbe el panel de matchmaking: ranking, matchmaking por donación y elección. */
class AsignacionesHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;
  private UUID donante;
  private long comedor;
  private long merendero;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    admin = escenario.admin();
    donante = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    comedor = escenario.crearEntidad("Comedor Los Pibes");
    escenario.crearNecesidad(comedor, "Arroz");
    merendero = escenario.crearEntidad("Merendero Sol");
    escenario.crearNecesidad(merendero, "Arroz");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void elSelectOfreceLasDonacionesEnDepositoArmadoEnElServidor() throws Exception {
    UUID enDeposito = escenario.crearDonacion(donante, "Arroz");
    UUID asignada = escenario.crearDonacion(donante, "Arroz");
    escenario.asignar(asignada, comedor);

    String pagina = escenario.get("/asignaciones", admin).body();

    assertTrue(pagina.contains("action=\"/asignaciones/donaciones\""), pagina);
    assertTrue(pagina.contains("<option value=\"" + enDeposito + "\""), pagina);
    assertFalse(pagina.contains("<option value=\"" + asignada + "\""), "solo las en depósito");
    assertFalse(pagina.contains("/api/v1"), "la vista no llama a la API");
  }

  @Test
  void elMatchmakingDeUnaDonacionRedirigeConAvisoYMuestraSuRanking() throws Exception {
    UUID donacion = escenario.crearDonacion(donante, "Arroz");
    UUID otra = escenario.crearDonacion(donante, "Arroz");

    HttpResponse<String> response =
        escenario.formulario("/asignaciones/donaciones/" + donacion, Map.of(), admin);

    assertEquals(302, response.statusCode(), response.body());
    String destino = response.headers().firstValue("Location").orElseThrow();
    assertEquals("/asignaciones?ok=propuesta", destino);
    String pagina = escenario.get(destino, admin).body();
    assertTrue(pagina.contains("Generamos la propuesta para la donación."), pagina);
    assertTrue(pagina.contains("action=\"/asignaciones/" + donacion + "\""), pagina);
    assertFalse(pagina.contains("action=\"/asignaciones/" + otra + "\""), "solo esa donación");
    assertEquals(1, pendientes());
    assertEquals("EN_DEPOSITO", escenario.estado(donacion));
  }

  @Test
  void elFormularioDelSelectEjecutaElMatchmakingDeLaDonacionElegida() throws Exception {
    UUID donacion = escenario.crearDonacion(donante, "Arroz");

    HttpResponse<String> response =
        escenario.formulario(
            "/asignaciones/donaciones", Map.of("donacion", donacion.toString()), admin);

    assertEquals(302, response.statusCode(), response.body());
    assertEquals(
        "/asignaciones?ok=propuesta", response.headers().firstValue("Location").orElseThrow());
    assertEquals(1, pendientes());
  }

  @Test
  void elRankingMuestraTodosLosCandidatosEnOrden() throws Exception {
    UUID donacion = escenario.crearDonacion(donante, "Arroz");
    escenario.formulario("/asignaciones/donaciones/" + donacion, Map.of(), admin);

    String pagina = escenario.get("/asignaciones", admin).body();

    assertTrue(pagina.contains("Comedor Los Pibes"), pagina);
    assertTrue(pagina.contains("Merendero Sol"), pagina);
    assertTrue(pagina.contains("1.º"), "muestra la posición en el ranking");
    assertTrue(pagina.contains("2.º"), "muestra la posición en el ranking");
    assertTrue(pagina.indexOf("1.º") < pagina.indexOf("2.º"));
    assertTrue(pagina.contains("value=\"" + comedor + "\""), pagina);
    assertTrue(pagina.contains("value=\"" + merendero + "\""), pagina);
  }

  @Test
  void laAdministracionPuedeElegirUnCandidatoQueNoEsElPrimero() throws Exception {
    UUID donacion = escenario.crearDonacion(donante, "Arroz");
    escenario.formulario("/asignaciones/donaciones/" + donacion, Map.of(), admin);
    long primera = elegidaPorDefecto(escenario.get("/asignaciones", admin).body());
    long segunda = primera == comedor ? merendero : comedor;

    HttpResponse<String> response =
        escenario.formulario(
            "/asignaciones/" + donacion, Map.of("entidad", String.valueOf(segunda)), admin);

    assertEquals(302, response.statusCode(), response.body());
    HttpResponse<String> detalle =
        escenario.json("GET", "/api/v1/donaciones/" + donacion, null, admin);
    assertEquals("ASIGNACION_REALIZADA", escenario.leer(detalle).get("estado").asText());
    assertEquals(segunda, escenario.leer(detalle).get("entidadBeneficiariaId").asLong());
  }

  @Test
  void unaDonacionInvalidaDa400ConErrorYNoCambiaNada() throws Exception {
    UUID enDeposito = escenario.crearDonacion(donante, "Arroz");
    UUID asignada = escenario.crearDonacion(donante, "Arroz");
    escenario.asignar(asignada, comedor);

    for (String id : new String[] {UUID.randomUUID().toString(), "no-es-un-id"}) {
      HttpResponse<String> response =
          escenario.formulario("/asignaciones/donaciones/" + id, Map.of(), admin);
      assertEquals(400, response.statusCode(), id);
      assertTrue(response.body().contains("Elegí una donación en depósito."), response.body());
      assertTrue(response.body().contains("<option value=\"" + enDeposito + "\""), "re-render");
    }

    HttpResponse<String> noEnDeposito =
        escenario.formulario("/asignaciones/donaciones/" + asignada, Map.of(), admin);
    assertEquals(400, noEnDeposito.statusCode());
    assertTrue(
        noEnDeposito.body().contains("sólo puede ejecutarse para donaciones en depósito"),
        noEnDeposito.body());

    HttpResponse<String> vacia =
        escenario.formulario("/asignaciones/donaciones", Map.of("donacion", ""), admin);
    assertEquals(400, vacia.statusCode());
    assertTrue(vacia.body().contains("Elegí una donación en depósito."), vacia.body());

    assertEquals(0, pendientes());
    assertEquals("EN_DEPOSITO", escenario.estado(enDeposito));
    assertEquals("ASIGNACION_REALIZADA", escenario.estado(asignada));
  }

  @Test
  void donantesYEntidadesNoEjecutanElMatchmaking() throws Exception {
    UUID donacion = escenario.crearDonacion(donante, "Arroz");
    String sofia = escenario.sesionDeDonante(donante, "sofia@example.org");
    String entidad = escenario.sesionDeEntidad(comedor, "comedor@example.org");

    for (String sesion : new String[] {sofia, entidad}) {
      assertEquals(
          403,
          escenario
              .formulario("/asignaciones/donaciones/" + donacion, Map.of(), sesion)
              .statusCode());
      assertEquals(
          403,
          escenario
              .formulario(
                  "/asignaciones/donaciones", Map.of("donacion", donacion.toString()), sesion)
              .statusCode());
    }
    assertEquals(0, pendientes());
  }

  @Test
  void elPanelDeMatchmakingYaNoExiste() throws Exception {
    assertEquals(404, escenario.get("/matchmaking", admin).statusCode());
  }

  private int pendientes() throws Exception {
    return escenario
        .leer(escenario.json("GET", "/api/v1/propuestas-asignacion", null, admin))
        .size();
  }

  private static long elegidaPorDefecto(String pagina) {
    Matcher matcher = Pattern.compile("value=\"(\\d+)\" checked").matcher(pagina);
    assertTrue(matcher.find(), pagina);
    return Long.parseLong(matcher.group(1));
  }
}
