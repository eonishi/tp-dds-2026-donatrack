package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import com.fasterxml.jackson.databind.JsonNode;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * La carga de una donación con varios bienes sin JavaScript ({@code /donaciones/nueva} y {@code
 * POST /donaciones}): los botones "Agregar bien" y "Quitar" vuelven a pedir el formulario al
 * servidor con lo cargado, y "Guardar" valida todo y crea las donaciones con {@code CargaDonacion}.
 * Solo la administración carga donaciones.
 */
class DonacionesAltaHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;
  private UUID sofia;
  private String cookieSofia;
  private String cookieComedor;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    admin = escenario.admin();
    sofia = escenario.crearDonante("Sofia", "30111222", "sofia@example.org");
    long comedor = escenario.crearEntidad("Comedor Los Pibes");
    cookieSofia = escenario.sesionDeDonante(sofia, "sofia@example.org");
    cookieComedor = escenario.sesionDeEntidad(comedor, "comedor@example.org");
    assertEquals(
        302,
        escenario
            .formulario("/catalogo", Map.of("nombre", "Lentejas", "categoria", "ALIMENTO"), admin)
            .statusCode());
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  // --- Formulario ---

  @Test
  void elFormularioNuevoArmaEnElServidorDonantesUnidadesCategoriasYUnaFila() throws Exception {
    HttpResponse<String> respuesta = escenario.get("/donaciones/nueva", admin);

    assertEquals(200, respuesta.statusCode(), "nueva no se toma como id de donación");
    String html = respuesta.body();
    assertTrue(html.contains("id=\"select-donante\""), html);
    assertTrue(html.contains("<option value=\"" + sofia + "\""), "la donante está en el select");
    for (String unidad : new String[] {"KILOGRAMOS", "UNIDADES", "LITROS"}) {
      assertTrue(html.contains("<option value=\"" + unidad + "\""), "unidad " + unidad);
    }
    for (String categoria : new String[] {"ALIMENTO", "MOBILIARIO", "VESTIMENTA"}) {
      assertTrue(html.contains("<option value=\"" + categoria + "\""), "categoría " + categoria);
    }
    assertTrue(html.contains("<option value=\"NUEVO\""), "estado de uso");
    assertTrue(html.contains("<option value=\"USADO\""), "estado de uso");
    assertTrue(html.contains("name=\"bienes[0].fechaVencimiento\""), html);
    assertTrue(html.contains("<option value=\"Lentejas\">"), "datalist con el catálogo");
    assertEquals(1, filas(html), "una fila por defecto");
    assertTrue(html.contains("action=\"/donaciones\""), html);
    assertFalse(html.contains("/api/v1"), "la vista no llama a la API");
  }

  @Test
  void elListadoDeLaAdministracionLlevaAlFormularioYElDeLaDonanteNo() throws Exception {
    assertTrue(escenario.get("/donaciones", admin).body().contains("href=\"/donaciones/nueva\""));
    assertFalse(
        escenario.get("/donaciones", cookieSofia).body().contains("href=\"/donaciones/nueva\""));
  }

  // --- Agregar y quitar filas ---

  @Test
  void agregarBienSumaUnaFilaYConservaLoCargado() throws Exception {
    int antes = cantidadDeDonaciones();
    Map<String, String> campos = donante();
    bien(campos, 0, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Paquetes de 1 kg", "", "2030-01-31");
    campos.put("accion", "agregar-bien");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(200, respuesta.statusCode(), respuesta.body());
    String html = respuesta.body();
    assertEquals(2, filas(html));
    String primera = fila(html, 0);
    assertTrue(primera.contains("<option value=\"ALIMENTO\" selected>"), primera);
    assertTrue(primera.contains("value=\"Arroz\""), primera);
    assertTrue(primera.contains("value=\"5\""), primera);
    assertTrue(primera.contains("<option value=\"KILOGRAMOS\" selected>"), primera);
    assertTrue(primera.contains("Paquetes de 1 kg"), primera);
    assertTrue(primera.contains("value=\"2030-01-31\""), primera);
    assertTrue(html.contains("<option value=\"" + sofia + "\" selected>"), "conserva la donante");
    assertFalse(fila(html, 1).contains("value=\"Arroz\""), "la fila nueva viene vacía");
    assertEquals(antes, cantidadDeDonaciones(), "agregar una fila no guarda nada");
  }

  @Test
  void quitarBienSacaEsaFilaYConservaLasOtras() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Arroz largo", "", "2030-01-31");
    bien(campos, 1, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "USADO", "");
    bien(campos, 2, "VESTIMENTA", "Camperas", "3", "UNIDADES", "Talle M", "NUEVO", "");
    campos.put("accion", "quitar-bien:1");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(200, respuesta.statusCode(), respuesta.body());
    String html = respuesta.body();
    assertEquals(2, filas(html));
    assertFalse(html.contains("value=\"Sillas\""), "se fue la fila elegida");
    assertTrue(fila(html, 0).contains("value=\"Arroz\""), fila(html, 0));
    String segunda = fila(html, 1);
    assertTrue(segunda.contains("value=\"Camperas\""), segunda);
    assertTrue(segunda.contains("<option value=\"NUEVO\" selected>"), segunda);
    assertTrue(segunda.contains("name=\"bienes[1].subcategoria\""), "se renumera");
  }

  @Test
  void quitarLaUnicaFilaDejaUnaFila() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Arroz largo", "", "2030-01-31");
    campos.put("accion", "quitar-bien:0");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(200, respuesta.statusCode(), respuesta.body());
    assertEquals(1, filas(respuesta.body()), "nunca menos de una fila");
  }

  // --- Guardar ---

  @Test
  void guardarCreaLasDonacionesYRedirigeConAviso() throws Exception {
    int antes = cantidadDeDonaciones();
    Map<String, String> campos = donante();
    bien(campos, 0, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Arroz largo", "", "2030-01-31");
    bien(campos, 1, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "NUEVO", "");
    campos.put("accion", "guardar");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(302, respuesta.statusCode(), respuesta.body());
    String destino = respuesta.headers().firstValue("Location").orElseThrow();
    assertEquals("/donaciones?ok=carga", destino);
    String listado = escenario.get(destino, admin).body();
    assertTrue(listado.contains("Registramos la carga."), listado);
    assertTrue(listado.contains("5 kilogramos de Arroz"), listado);
    assertTrue(listado.contains("2 unidades de Sillas"), listado);
    assertEquals(antes + 2, cantidadDeDonaciones(), "una donación por segmento");

    JsonNode sillas = bienDe("Sillas");
    assertEquals("NUEVO", sillas.get("estadoDeUso").asText());
    assertEquals("MOBILIARIO", sillas.get("categoria").asText());
    JsonNode arroz = bienDe("Arroz");
    // La API serializa LocalDate como [año, mes, día].
    assertEquals("[2030,1,31]", arroz.get("fechaVencimiento").toString());
    assertEquals("Arroz largo", arroz.get("descripcion").asText());
    assertTrue(escenario.get("/donaciones", cookieSofia).body().contains("2 unidades de Sillas"));
  }

  @Test
  void unAlimentoQuedaSinEstadoDeUsoAunqueSeHayaMandado() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Arroz largo", "USADO", "2030-01-31");
    campos.put("accion", "guardar");

    assertEquals(302, escenario.formulario("/donaciones", campos, admin).statusCode());

    assertEquals("NO_APLICA", bienDe("Arroz").get("estadoDeUso").asText());
  }

  @Test
  void unAlimentoSinVencimientoDa400ConLaFilaYNoGuardaNada() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "NUEVO", "");
    bien(campos, 1, "ALIMENTO", "Arroz", "5", "KILOGRAMOS", "Arroz largo", "", "");

    rechaza(campos, "Bien 2: indicá la fecha de vencimiento.");
  }

  @Test
  void unMuebleSinEstadoDeUsoDa400() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "", "");

    rechaza(campos, "Bien 1: elegí si es nuevo o usado.");
  }

  @Test
  void unaCantidadQueNoEsPositivaDa400() throws Exception {
    Map<String, String> campos = donante();
    bien(campos, 0, "MOBILIARIO", "Sillas", "0", "UNIDADES", "De madera", "NUEVO", "");

    rechaza(campos, "Bien 1: la cantidad tiene que ser mayor a cero.");
  }

  @Test
  void sinDonanteDa400() throws Exception {
    Map<String, String> campos = new LinkedHashMap<>();
    campos.put("donanteId", "");
    bien(campos, 0, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "NUEVO", "");

    rechaza(campos, "Elegí la persona donante.");
  }

  @Test
  void unaSubcategoriaDelCatalogoConOtraCategoriaDa400() throws Exception {
    int antes = cantidadDeDonaciones();
    Map<String, String> campos = donante();
    bien(campos, 0, "MOBILIARIO", "Lentejas", "2", "UNIDADES", "Bolsas", "NUEVO", "");
    campos.put("accion", "guardar");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertTrue(
        respuesta.body().contains("Bien 1: Lentejas está en el catálogo como Alimentos."),
        respuesta.body());
    assertEquals(antes, cantidadDeDonaciones());
  }

  // --- Acceso ---

  @Test
  void donanteYEntidadReciben403YNoSeGuardaNada() throws Exception {
    int antes = cantidadDeDonaciones();
    Map<String, String> campos = donante();
    bien(campos, 0, "MOBILIARIO", "Sillas", "2", "UNIDADES", "De madera", "NUEVO", "");
    campos.put("accion", "guardar");

    for (String cookie : new String[] {cookieSofia, cookieComedor}) {
      assertEquals(403, escenario.get("/donaciones/nueva", cookie).statusCode());
      assertEquals(403, escenario.formulario("/donaciones", campos, cookie).statusCode());
    }
    assertEquals(antes, cantidadDeDonaciones());
  }

  // --- Ayudas ---

  private void rechaza(Map<String, String> campos, String error) throws Exception {
    int antes = cantidadDeDonaciones();
    campos.put("accion", "guardar");

    HttpResponse<String> respuesta = escenario.formulario("/donaciones", campos, admin);

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    String html = respuesta.body();
    assertTrue(html.contains(error), html);
    assertTrue(html.contains("value=\"Sillas\""), "conserva lo cargado");
    assertTrue(html.contains("De madera"), "conserva la descripción");
    assertEquals(antes, cantidadDeDonaciones(), "no guarda nada");
  }

  private Map<String, String> donante() {
    Map<String, String> campos = new LinkedHashMap<>();
    campos.put("donanteId", sofia.toString());
    return campos;
  }

  private static void bien(
      Map<String, String> campos,
      int i,
      String categoria,
      String subcategoria,
      String cantidad,
      String unidad,
      String descripcion,
      String estadoDeUso,
      String vence) {
    String p = "bienes[" + i + "].";
    campos.put(p + "categoria", categoria);
    campos.put(p + "subcategoria", subcategoria);
    campos.put(p + "cantidad", cantidad);
    campos.put(p + "unidad", unidad);
    campos.put(p + "descripcion", descripcion);
    campos.put(p + "estadoDeUso", estadoDeUso);
    campos.put(p + "fechaVencimiento", vence);
  }

  private int cantidadDeDonaciones() throws Exception {
    return escenario.leer(escenario.json("GET", "/api/v1/donaciones", null, admin)).size();
  }

  /** El bien de esa subcategoría, como lo devuelve la API. */
  private JsonNode bienDe(String subcategoria) throws Exception {
    for (JsonNode donacion :
        escenario.leer(escenario.json("GET", "/api/v1/donaciones", null, admin))) {
      for (JsonNode bien : donacion.get("bienes")) {
        if (subcategoria.equals(bien.get("subcategoria").asText())) {
          return bien;
        }
      }
    }
    throw new AssertionError("No hay un bien de " + subcategoria);
  }

  private static int filas(String html) {
    Matcher m = Pattern.compile("data-bien=\"\\d+\"").matcher(html);
    int filas = 0;
    while (m.find()) {
      filas++;
    }
    return filas;
  }

  /** El HTML de la fila {@code i}: del {@code fieldset} con {@code data-bien="i"} a su cierre. */
  private static String fila(String html, int i) {
    int desde = html.indexOf("data-bien=\"" + i + "\"");
    assertTrue(desde >= 0, "no está la fila " + i);
    return html.substring(desde, html.indexOf("</fieldset>", desde));
  }
}
