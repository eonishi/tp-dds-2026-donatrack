package ar.edu.utn.donatrack.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import com.fasterxml.jackson.databind.JsonNode;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Regresión del alta de necesidades por la API JSON: la vista {@code /necesidades} tiene su propia
 * validación de formulario y la API conserva la suya.
 */
class NecesidadesApiHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private long entidad;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    entidad = escenario.crearEntidad("Comedor Los Pibes");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void unaRecurrenteSinPeriodoSigueDando400ConElMismoError() throws Exception {
    HttpResponse<String> response = alta("\"tipo\":\"RECURRENTE\",");

    assertEquals(400, response.statusCode(), response.body());
    JsonNode error = escenario.leer(response);
    assertEquals("INVALID_ARGUMENT", error.get("code").asText(), response.body());
    assertEquals(
        "periodo es obligatorio para una necesidad recurrente.",
        error.get("message").asText(),
        response.body());
    assertEquals(0, listar().size());
  }

  @Test
  void unaRecurrenteConPeriodoSigueDando201() throws Exception {
    HttpResponse<String> response = alta("\"tipo\":\"RECURRENTE\",\"periodo\":\"SEMANAL\",");

    assertEquals(201, response.statusCode(), response.body());
    JsonNode creada = escenario.leer(response);
    assertEquals("RECURRENTE", creada.get("tipo").asText());
    assertEquals("SEMANAL", creada.get("periodo").asText());
    assertEquals(1, listar().size());
  }

  private HttpResponse<String> alta(String tipo) throws Exception {
    return escenario.json(
        "POST",
        "/api/v1/beneficiarias/" + entidad + "/necesidades",
        "{"
            + tipo
            + "\"descripcion\":\"Abrigo\",\"cantidadObjetivo\":10,\"unidad\":\"UNIDADES\","
            + "\"subcategoria\":\"Camperas\",\"categoria\":\"VESTIMENTA\"}",
        escenario.admin());
  }

  private JsonNode listar() throws Exception {
    return escenario.leer(
        escenario.json(
            "GET", "/api/v1/beneficiarias/" + entidad + "/necesidades", null, escenario.admin()));
  }
}
