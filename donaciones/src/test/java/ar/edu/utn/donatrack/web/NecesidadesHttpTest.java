package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import com.fasterxml.jackson.databind.JsonNode;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Una sola ruta {@code /necesidades}: la entidad ve y carga las suyas; la administración elige la
 * entidad con {@code ?entidad={id}}; la persona donante no entra.
 */
class NecesidadesHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;
  private long comedor;
  private long hogar;
  private String cookieComedor;
  private String cookieHogar;
  private String cookieSofia;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    admin = escenario.admin();
    comedor = escenario.crearEntidad("Comedor Los Pibes");
    hogar = escenario.crearEntidad("Hogar del Sol");
    escenario.crearNecesidad(comedor, "Arroz");
    escenario.crearNecesidad(hogar, "Frazadas");
    cookieComedor = escenario.sesionDeEntidad(comedor, "comedor@example.org");
    cookieHogar = escenario.sesionDeEntidad(hogar, "hogar@example.org");
    UUID sofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    cookieSofia = escenario.sesionDeDonante(sofia, "sofia@example.org");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  // --- Entidad ---

  @Test
  void laEntidadVeSoloSusNecesidadesYElFormulario() throws Exception {
    HttpResponse<String> response = escenario.get("/necesidades", cookieComedor);

    assertEquals(200, response.statusCode());
    String html = response.body();
    assertTrue(html.contains(enLista("Arroz")), html);
    assertFalse(html.contains(enLista("Frazadas")), "no ve las de otra entidad");
    assertTrue(
        html.contains("method=\"post\" action=\"/necesidades\""), "tiene el formulario de alta");
    assertFalse(html.contains("name=\"entidad\""), "la entidad no elige entidad");
    assertFalse(html.contains("/api/v1"), "la vista no llama a la API");
    assertFalse(html.contains("panel.js"), "la vista no usa el panel");
  }

  @Test
  void laEntidadCargaUnaNecesidadPorUnicaVez() throws Exception {
    HttpResponse<String> alta = alta(cookieComedor, campos("EXTRAORDINARIA", null, "Leche"));

    assertEquals(302, alta.statusCode(), alta.body());
    String destino = alta.headers().firstValue("Location").orElseThrow();
    assertEquals("/necesidades?ok=agregada", destino);
    String pagina = escenario.get(destino, cookieComedor).body();
    assertTrue(pagina.contains("Agregamos la necesidad."), pagina);
    assertTrue(pagina.contains("Leche"));
    assertTrue(pagina.contains("Por única vez"));
    assertEquals(2, necesidades(comedor).size());
  }

  @Test
  void laEntidadCargaUnaNecesidadRecurrenteConSuPeriodo() throws Exception {
    HttpResponse<String> alta = alta(cookieComedor, campos("RECURRENTE", "MENSUAL", "Camperas"));

    assertEquals(302, alta.statusCode(), alta.body());
    String pagina = escenario.get("/necesidades", cookieComedor).body();
    assertTrue(pagina.contains("Camperas"));
    assertTrue(pagina.contains("Todos los meses"));
    JsonNode guardada = buscar(necesidades(comedor), "Camperas");
    assertEquals("RECURRENTE", guardada.get("tipo").asText());
    assertEquals("MENSUAL", guardada.get("periodo").asText());
  }

  @Test
  void unaRecurrenteSinPeriodoDa400YNoSeGuarda() throws Exception {
    HttpResponse<String> respuesta = alta(cookieComedor, campos("RECURRENTE", null, "Camperas"));

    assertEquals(400, respuesta.statusCode());
    assertTrue(respuesta.body().contains("Elegí cada cuánto."), respuesta.body());
    assertTrue(respuesta.body().contains("value=\"Camperas\""), "conserva lo cargado");
    assertEquals(1, necesidades(comedor).size());
  }

  @Test
  void unaNecesidadIncompletaMuestraElErrorSinPerderLoCargado() throws Exception {
    Map<String, String> campos = campos("EXTRAORDINARIA", null, "Leche");
    campos.put("cantidad", "cero");

    HttpResponse<String> respuesta = alta(cookieComedor, campos);

    assertEquals(400, respuesta.statusCode());
    assertTrue(respuesta.body().contains("La cantidad tiene que ser un número."));
    assertTrue(respuesta.body().contains("value=\"Leche\""));
    assertEquals(1, necesidades(comedor).size());
  }

  @Test
  void laEntidadEliminaUnaNecesidadPropia() throws Exception {
    String id = necesidades(comedor).get(0).get("id").asText();

    HttpResponse<String> baja =
        escenario.formulario("/necesidades/" + id + "/eliminar", Map.of(), cookieComedor);

    assertEquals(302, baja.statusCode());
    assertEquals("/necesidades?ok=eliminada", baja.headers().firstValue("Location").orElseThrow());
    assertTrue(
        escenario
            .get("/necesidades?ok=eliminada", cookieComedor)
            .body()
            .contains("Eliminamos la necesidad."));
    assertEquals(0, necesidades(comedor).size());
  }

  @Test
  void unaEntidadNoPuedeEliminarNecesidadesAjenas() throws Exception {
    String id = necesidades(comedor).get(0).get("id").asText();

    HttpResponse<String> baja =
        escenario.formulario("/necesidades/" + id + "/eliminar", Map.of(), cookieHogar);

    assertEquals(404, baja.statusCode());
    assertEquals(1, necesidades(comedor).size());
  }

  @Test
  void unaEntidadNoPuedeCargarEnOtraEntidadAunqueMandeEntidadId() throws Exception {
    Map<String, String> campos = campos("EXTRAORDINARIA", null, "Leche");
    campos.put("entidadId", String.valueOf(hogar));

    assertEquals(302, alta(cookieComedor, campos).statusCode());

    assertEquals(2, necesidades(comedor).size(), "se cargó en la suya");
    assertEquals(1, necesidades(hogar).size(), "la otra no cambió");
  }

  // --- Administración ---

  @Test
  void laAdministracionEligeLaEntidadEnUnSelect() throws Exception {
    HttpResponse<String> response = escenario.get("/necesidades", admin);

    assertEquals(200, response.statusCode());
    String html = response.body();
    assertTrue(html.contains("name=\"entidad\""), html);
    assertTrue(html.contains("value=\"" + comedor + "\""));
    assertTrue(html.contains("Comedor Los Pibes"));
    assertTrue(html.contains("Hogar del Sol"));
    assertFalse(html.contains("Arroz"), "sin elegir entidad no hay lista");
    assertFalse(html.contains("method=\"post\" action=\"/necesidades\""), "ni formulario de alta");
  }

  @Test
  void laAdministracionVeLasNecesidadesDeLaEntidadElegida() throws Exception {
    HttpResponse<String> response = escenario.get("/necesidades?entidad=" + hogar, admin);

    assertEquals(200, response.statusCode());
    String html = response.body();
    assertTrue(html.contains(enLista("Frazadas")), html);
    assertFalse(html.contains(enLista("Arroz")), "solo las de la entidad elegida");
    assertTrue(html.contains("name=\"entidadId\" value=\"" + hogar + "\""));
  }

  @Test
  void unaEntidadInexistenteEnElSelectDa404() throws Exception {
    assertEquals(404, escenario.get("/necesidades?entidad=999999", admin).statusCode());
    assertEquals(404, escenario.get("/necesidades?entidad=abc", admin).statusCode());
  }

  @Test
  void laAdministracionCargaYEliminaNecesidadesDeUnaEntidad() throws Exception {
    Map<String, String> campos = campos("RECURRENTE", "SEMANAL", "Pañales");
    campos.put("entidadId", String.valueOf(hogar));

    HttpResponse<String> alta = alta(admin, campos);

    assertEquals(302, alta.statusCode(), alta.body());
    String destino = alta.headers().firstValue("Location").orElseThrow();
    assertEquals("/necesidades?entidad=" + hogar + "&ok=agregada", destino);
    String pagina = escenario.get(destino, admin).body();
    assertTrue(pagina.contains("Agregamos la necesidad."), pagina);
    assertTrue(pagina.contains("Pañales"));
    assertTrue(pagina.contains("Todas las semanas"));
    String id = buscar(necesidades(hogar), "Pañales").get("id").asText();

    HttpResponse<String> baja =
        escenario.formulario(
            "/necesidades/" + id + "/eliminar", Map.of("entidadId", String.valueOf(hogar)), admin);

    assertEquals(302, baja.statusCode());
    assertEquals(
        "/necesidades?entidad=" + hogar + "&ok=eliminada",
        baja.headers().firstValue("Location").orElseThrow());
    assertEquals(1, necesidades(hogar).size());
  }

  @Test
  void laAdministracionSinEntidadDa400YNoGuardaNada() throws Exception {
    HttpResponse<String> respuesta = alta(admin, campos("EXTRAORDINARIA", null, "Leche"));

    assertEquals(400, respuesta.statusCode());
    assertTrue(respuesta.body().contains("Elegí la entidad."), respuesta.body());
    assertEquals(1, necesidades(comedor).size());
    assertEquals(1, necesidades(hogar).size());
  }

  @Test
  void laAdministracionConEntidadInexistenteDa404YNoGuardaNada() throws Exception {
    Map<String, String> campos = campos("EXTRAORDINARIA", null, "Leche");
    campos.put("entidadId", "999999");

    assertEquals(404, alta(admin, campos).statusCode());
    assertEquals(1, necesidades(comedor).size());
    assertEquals(1, necesidades(hogar).size());
  }

  @Test
  void laAdministracionNoEliminaUnaNecesidadDeOtraEntidadQueLaIndicada() throws Exception {
    String id = necesidades(comedor).get(0).get("id").asText();

    HttpResponse<String> baja =
        escenario.formulario(
            "/necesidades/" + id + "/eliminar", Map.of("entidadId", String.valueOf(hogar)), admin);

    assertEquals(404, baja.statusCode());
    assertEquals(1, necesidades(comedor).size());
  }

  // --- Sin acceso y rutas viejas ---

  @Test
  void laPersonaDonanteNoEntra() throws Exception {
    String id = necesidades(comedor).get(0).get("id").asText();

    assertEquals(403, escenario.get("/necesidades", cookieSofia).statusCode());
    assertEquals(403, alta(cookieSofia, campos("EXTRAORDINARIA", null, "Leche")).statusCode());
    assertEquals(
        403,
        escenario
            .formulario("/necesidades/" + id + "/eliminar", Map.of(), cookieSofia)
            .statusCode());
    assertEquals(1, necesidades(comedor).size());
  }

  @Test
  void lasRutasViejasDeLaEntidadYaNoExisten() throws Exception {
    String id = necesidades(comedor).get(0).get("id").asText();

    assertEquals(404, escenario.get("/entidad/necesidades", cookieComedor).statusCode());
    assertEquals(
        404,
        escenario
            .formulario(
                "/entidad/necesidades", campos("EXTRAORDINARIA", null, "Leche"), cookieComedor)
            .statusCode());
    assertEquals(
        404,
        escenario
            .formulario("/entidad/necesidades/" + id + "/eliminar", Map.of(), cookieComedor)
            .statusCode());
    assertEquals(1, necesidades(comedor).size());
  }

  /**
   * El título de una necesidad en la lista (las sugerencias del formulario son de todo el
   * catálogo).
   */
  private static String enLista(String que) {
    return "mb-1\">" + que + " <span";
  }

  private HttpResponse<String> alta(String cookie, Map<String, String> campos) throws Exception {
    return escenario.formulario("/necesidades", campos, cookie);
  }

  private static Map<String, String> campos(String tipo, String periodo, String que) {
    Map<String, String> campos = new HashMap<>();
    campos.put("tipo", tipo);
    if (periodo != null) {
      campos.put("periodo", periodo);
    }
    campos.put("categoria", "VESTIMENTA");
    campos.put("subcategoria", que);
    campos.put("cantidad", "20");
    campos.put("unidad", "UNIDADES");
    campos.put("descripcion", "Para el invierno");
    return campos;
  }

  /** Las necesidades guardadas, leídas por la API (interfaz pública), no por la vista. */
  private JsonNode necesidades(long entidad) throws Exception {
    HttpResponse<String> response =
        escenario.json("GET", "/api/v1/beneficiarias/" + entidad + "/necesidades", null, admin);
    assertEquals(200, response.statusCode(), response.body());
    return escenario.leer(response);
  }

  private static JsonNode buscar(JsonNode necesidades, String subcategoria) {
    for (JsonNode necesidad : necesidades) {
      if (subcategoria.equals(necesidad.get("subcategoria").asText())) {
        return necesidad;
      }
    }
    throw new AssertionError("No está la necesidad " + subcategoria + ": " + necesidades);
  }
}
