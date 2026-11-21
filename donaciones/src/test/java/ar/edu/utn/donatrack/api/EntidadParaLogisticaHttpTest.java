package ar.edu.utn.donatrack.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.ubicacion.UbicadorEntidades;
import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import com.fasterxml.jackson.databind.JsonNode;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Logística arma las rutas con {@code GET /beneficiarias/{id}}: la entidad completa, coordenadas
 * incluidas, con la clave interna. El resto de las rutas de entidades sigue cerrado para ella.
 */
class EntidadParaLogisticaHttpTest {
  private static final List<String> CAMPOS =
      List.of(
          "id", "razonSocial", "direccion", "telefono", "correos", "necesidades", "coordenadas");

  private Javalin app;
  private EscenarioHttp escenario;
  private long comedor;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    comedor = escenario.crearEntidad("Comedor Ubicacion");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void logisticaLeeLaEntidadCompletaConSusCoordenadas() throws Exception {
    new UbicadorEntidades(
            new BeneficiariosRepository(), direccion -> Optional.of(ApiDePrueba.UBICACION), 0)
        .ubicarPendientes();

    HttpResponse<String> response =
        escenario.interno("GET", "/api/v1/beneficiarias/" + comedor, null);

    assertEquals(200, response.statusCode(), response.body());
    JsonNode entidad = escenario.leer(response);
    assertEquals(CAMPOS, campos(entidad));
    assertEquals(comedor, entidad.get("id").asLong());
    assertEquals("Comedor Ubicacion", entidad.get("razonSocial").asText());
    assertEquals("Calle 123", entidad.get("direccion").asText());
    assertEquals(List.of("latitud", "longitud"), campos(entidad.get("coordenadas")));
    assertEquals(
        ApiDePrueba.UBICACION.latitud(), entidad.get("coordenadas").get("latitud").asDouble());
    assertEquals(
        ApiDePrueba.UBICACION.longitud(), entidad.get("coordenadas").get("longitud").asDouble());
  }

  @Test
  void unaEntidadSinUbicarTieneCoordenadasNull() throws Exception {
    HttpResponse<String> response =
        escenario.interno("GET", "/api/v1/beneficiarias/" + comedor, null);

    assertEquals(200, response.statusCode(), response.body());
    JsonNode entidad = escenario.leer(response);
    assertEquals(CAMPOS, campos(entidad));
    assertTrue(entidad.get("coordenadas").isNull());
  }

  @Test
  void unaEntidadInexistenteDa404() throws Exception {
    assertEquals(404, escenario.interno("GET", "/api/v1/beneficiarias/999999", null).statusCode());
  }

  @Test
  void laRutaDeUbicacionYaNoExiste() throws Exception {
    assertEquals(
        404,
        escenario
            .get("/api/v1/beneficiarias/" + comedor + "/ubicacion", escenario.admin())
            .statusCode());
  }

  @Test
  void conLaClaveInternaElRestoDeLasRutasDeEntidadesSigueEn401() throws Exception {
    String entidad = "/api/v1/beneficiarias/" + comedor;
    String cambio =
        "{\"razonSocial\":\"Otro\",\"direccion\":\"Calle 9\",\"telefono\":\"1111111111\"}";

    assertEquals(401, escenario.interno("GET", "/api/v1/beneficiarias", null).statusCode());
    assertEquals(401, escenario.interno("POST", "/api/v1/beneficiarias", cambio).statusCode());
    assertEquals(401, escenario.interno("PUT", entidad, cambio).statusCode());
    assertEquals(401, escenario.interno("DELETE", entidad, null).statusCode());
    assertEquals(
        "Comedor Ubicacion",
        escenario.leer(escenario.get(entidad, escenario.admin())).get("razonSocial").asText());
  }

  @Test
  void laAdministracionYLaEntidadSiguenViendoLaEntidad() throws Exception {
    String sesionEntidad = escenario.sesionDeEntidad(comedor, "comedor@example.org");

    for (String cookie : List.of(escenario.admin(), sesionEntidad)) {
      HttpResponse<String> response = escenario.get("/api/v1/beneficiarias/" + comedor, cookie);
      assertEquals(200, response.statusCode(), response.body());
      assertEquals(CAMPOS, campos(escenario.leer(response)));
    }
  }

  @Test
  void losDonantesNoVenLaEntidad() throws Exception {
    UUID sofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    String donante = escenario.sesionDeDonante(sofia, "sofia@example.org");
    String ruta = "/api/v1/beneficiarias/" + comedor;

    assertEquals(403, escenario.get(ruta, donante).statusCode());
    assertEquals(401, escenario.get(ruta, "").statusCode());
  }

  private static List<String> campos(JsonNode nodo) {
    List<String> nombres = new ArrayList<>();
    nodo.fieldNames().forEachRemaining(nombres::add);
    return nombres;
  }
}
