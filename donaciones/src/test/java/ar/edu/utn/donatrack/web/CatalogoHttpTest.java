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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** El catálogo de subcategorías se ve y se amplía desde el servidor, solo con la administración. */
class CatalogoHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;
  private String sofia;
  private String comedor;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    admin = escenario.admin();
    UUID donante = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    long entidad = escenario.crearEntidad("Comedor Los Pibes");
    sofia = escenario.sesionDeDonante(donante, "sofia@example.org");
    comedor = escenario.sesionDeEntidad(entidad, "comedor@example.org");
    alta("Arroz", "ALIMENTO");
    alta("Camperas", "VESTIMENTA");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void listaLasSubcategoriasAgrupadasPorCategoria() throws Exception {
    HttpResponse<String> response = escenario.get("/catalogo", admin);

    assertEquals(200, response.statusCode());
    String body = response.body();
    assertTrue(body.contains("Alimentos"), body);
    assertTrue(body.contains("Vestimenta"), body);
    assertTrue(body.indexOf("Alimentos") < body.indexOf("Arroz"), "Arroz va bajo Alimentos");
    assertTrue(
        body.indexOf("Vestimenta") < body.indexOf("Camperas"), "Camperas va bajo Vestimenta");
    assertTrue(body.contains("action=\"/catalogo\""), "tiene el formulario de alta");
    assertFalse(body.contains("/api/v1"), "la vista no llama a la API");
    assertFalse(body.contains("panel.js"), "la vista no usa el panel");
  }

  @Test
  void elAltaRedirigeConAvisoYLaSubcategoriaApareceEnElCatalogo() throws Exception {
    int antes = cantidad();

    HttpResponse<String> response =
        escenario.formulario(
            "/catalogo", Map.of("nombre", "Sillas", "categoria", "MOBILIARIO"), admin);

    assertEquals(302, response.statusCode());
    String destino = response.headers().firstValue("Location").orElseThrow();
    assertTrue(destino.startsWith("/catalogo?ok="), destino);
    String pagina = escenario.get(destino, admin).body();
    assertTrue(pagina.contains("Agregamos la subcategoría al catálogo."), pagina);
    assertTrue(pagina.indexOf("Mobiliario") < pagina.indexOf("Sillas"), pagina);
    assertEquals(antes + 1, cantidad());
  }

  @Test
  void unNombreRepetidoDa400ConElFormularioCargadoYNoCambiaElCatalogo() throws Exception {
    int antes = cantidad();

    HttpResponse<String> response =
        escenario.formulario(
            "/catalogo", Map.of("nombre", "Arroz", "categoria", "VESTIMENTA"), admin);

    assertEquals(400, response.statusCode());
    String body = response.body();
    assertTrue(body.contains("Ya existe una subcategoría con ese nombre."), body);
    assertTrue(body.contains("value=\"Arroz\""), "conserva el nombre cargado");
    assertTrue(body.contains("value=\"VESTIMENTA\" selected"), "conserva la categoría elegida");
    assertEquals(antes, cantidad());
  }

  @Test
  void unNombreVacioOUnaCategoriaInvalidaDan400SinCambiarElCatalogo() throws Exception {
    int antes = cantidad();

    HttpResponse<String> vacio =
        escenario.formulario("/catalogo", Map.of("nombre", "  ", "categoria", "ALIMENTO"), admin);
    HttpResponse<String> invalida =
        escenario.formulario("/catalogo", Map.of("nombre", "Mesas", "categoria", "OTRA"), admin);

    assertEquals(400, vacio.statusCode());
    assertTrue(vacio.body().contains("Indicá el nombre de la subcategoría."), vacio.body());
    assertEquals(400, invalida.statusCode());
    assertTrue(invalida.body().contains("Elegí una categoría."), invalida.body());
    assertTrue(invalida.body().contains("value=\"Mesas\""), "conserva el nombre cargado");
    assertEquals(antes, cantidad());
  }

  @Test
  void donantesYEntidadesNoEntranAlCatalogoNiLoModifican() throws Exception {
    int antes = cantidad();
    for (String sesion : new String[] {sofia, comedor}) {
      assertEquals(403, escenario.get("/catalogo", sesion).statusCode());
      assertEquals(
          403,
          escenario
              .formulario("/catalogo", Map.of("nombre", "Intrusa", "categoria", "ALIMENTO"), sesion)
              .statusCode());
    }
    assertEquals(antes, cantidad());
  }

  private void alta(String nombre, String categoria) throws Exception {
    HttpResponse<String> response =
        escenario.json(
            "POST",
            "/api/v1/subcategorias",
            "{\"nombre\":\"" + nombre + "\",\"categoria\":\"" + categoria + "\"}",
            admin);
    assertEquals(201, response.statusCode(), response.body());
  }

  private int cantidad() throws Exception {
    return escenario.leer(escenario.json("GET", "/api/v1/subcategorias", null, admin)).size();
  }
}
