package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp.Archivo;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Las acciones de la administración sobre {@code /donaciones/{id}}: cambiar el estado, subir fotos
 * y eliminar. Cada una es un {@code POST} a un subrecurso con Post/Redirect/Get; si falla, la misma
 * página vuelve con 400, el error y lo cargado. Donante y entidad reciben 403 y nada cambia.
 */
class DonacionesAccionesHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private String admin;
  private String cookieSofia;
  private String cookieComedor;
  // De Sofía: arroz en camino al comedor; fideos en depósito (con una propuesta pendiente);
  // polenta asignada al comedor.
  private UUID arroz;
  private UUID fideos;
  private UUID polenta;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    UUID sofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    long comedor = escenario.crearEntidad("Comedor Los Pibes");
    escenario.crearNecesidad(comedor, "Arroz");
    escenario.crearNecesidad(comedor, "Polenta");
    escenario.crearNecesidad(comedor, "Fideos");
    admin = escenario.admin();
    cookieSofia = escenario.sesionDeDonante(sofia, "sofia@example.org");
    cookieComedor = escenario.sesionDeEntidad(comedor, "comedor@example.org");

    arroz = escenario.crearDonacion(sofia, "Arroz");
    fideos = escenario.crearDonacion(sofia, "Fideos");
    polenta = escenario.crearDonacion(sofia, "Polenta");
    escenario.llevarATraslado(arroz, comedor);
    escenario.asignar(polenta, comedor);
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  // --- Cambio de estado ---

  @Test
  void laAdministracionLlevaUnaDonacionHastaLaEntregaFallida() throws Exception {
    HttpResponse<String> lista = estado(polenta, "LISTA_PARA_ENTREGAR", "", "", admin);
    assertEquals(302, lista.statusCode(), lista.body());
    assertEquals(
        "/donaciones/" + polenta + "?ok=estado", lista.headers().firstValue("Location").get());
    assertEquals("LISTA_PARA_ENTREGAR", escenario.estado(polenta));
    assertTrue(
        escenario
            .get("/donaciones/" + polenta + "?ok=estado", admin)
            .body()
            .contains("Actualizamos el estado de la donación."));

    HttpResponse<String> traslado = estado(polenta, "EN_TRASLADO", "AB123CD", "", admin);
    assertEquals(302, traslado.statusCode(), traslado.body());
    assertEquals("EN_TRASLADO", escenario.estado(polenta));

    HttpResponse<String> falla =
        estado(polenta, "ENTREGA_FALLIDA", "", "No había nadie en el comedor", admin);
    assertEquals(302, falla.statusCode(), falla.body());
    assertEquals("ENTREGA_FALLIDA", escenario.estado(polenta));
    String detalle = escenario.get("/donaciones/" + polenta, admin).body();
    assertTrue(detalle.contains("No había nadie en el comedor"), detalle);
  }

  @Test
  void unaTransicionInvalidaDa400YNoCambiaElEstado() throws Exception {
    HttpResponse<String> respuesta = estado(fideos, "ENTREGADA", "", "", admin);

    assertEquals(400, respuesta.statusCode());
    assertTrue(
        respuesta.body().contains("Elegí un estado al que pueda pasar la donación."),
        respuesta.body());
    assertTrue(respuesta.body().contains("10 kilogramos de Fideos"), "re-renderiza el detalle");
    assertEquals("EN_DEPOSITO", escenario.estado(fideos));

    assertEquals(400, estado(fideos, "NO_EXISTE", "", "", admin).statusCode());
    assertEquals("EN_DEPOSITO", escenario.estado(fideos));
  }

  @Test
  void sinCamionNoSaleATrasladoYConservaLoCargado() throws Exception {
    assertEquals(302, estado(polenta, "LISTA_PARA_ENTREGAR", "", "", admin).statusCode());

    HttpResponse<String> respuesta = estado(polenta, "EN_TRASLADO", " ", "Sale mañana", admin);

    assertEquals(400, respuesta.statusCode());
    String html = respuesta.body();
    assertTrue(html.contains("Indicá la patente del camión que la lleva."), html);
    assertTrue(html.contains("<option value=\"EN_TRASLADO\" selected>"), "conserva lo elegido");
    assertTrue(html.contains("Sale mañana"), "conserva lo escrito");
    assertEquals("LISTA_PARA_ENTREGAR", escenario.estado(polenta));
  }

  @Test
  void sinJustificacionNoSeRegistraLaFalla() throws Exception {
    HttpResponse<String> respuesta = estado(arroz, "ENTREGA_FALLIDA", "ZZ999ZZ", "  ", admin);

    assertEquals(400, respuesta.statusCode());
    assertTrue(respuesta.body().contains("Contá por qué falló la entrega."), respuesta.body());
    assertTrue(respuesta.body().contains("value=\"ZZ999ZZ\""), "conserva la patente escrita");
    assertEquals("EN_TRASLADO", escenario.estado(arroz));
  }

  @Test
  void elSelectOfreceSoloLasTransicionesValidasYLosCamposSiempre() throws Exception {
    String enCamino = escenario.get("/donaciones/" + arroz, admin).body();
    assertEquals(List.of("ENTREGADA", "ENTREGA_FALLIDA"), opciones(enCamino), "desde En camino");
    assertTrue(enCamino.contains("action=\"/donaciones/" + arroz + "/estado\""));
    assertTrue(enCamino.contains("name=\"camion\""));
    assertTrue(enCamino.contains("name=\"justificacion\""));

    String enDeposito = escenario.get("/donaciones/" + fideos, admin).body();
    assertEquals(List.of("VENCIDA"), opciones(enDeposito), "desde En depósito");
    assertTrue(enDeposito.contains("name=\"camion\""));
    assertTrue(enDeposito.contains("name=\"justificacion\""));

    String asignada = escenario.get("/donaciones/" + polenta, admin).body();
    assertEquals(List.of("LISTA_PARA_ENTREGAR"), opciones(asignada), "desde Asignada");
  }

  @Test
  void laDonanteYLaEntidadNoVenLasAcciones() throws Exception {
    for (String cookie : new String[] {cookieSofia, cookieComedor}) {
      String html = escenario.get("/donaciones/" + polenta, cookie).body();
      assertTrue(html.contains("10 kilogramos de Polenta"), html);
      assertFalse(html.contains("/donaciones/" + polenta + "/estado"));
      assertFalse(html.contains("/donaciones/" + polenta + "/fotos"));
      assertFalse(html.contains("/donaciones/" + polenta + "/eliminar"));
    }
  }

  // --- Fotos ---

  @Test
  void laAdministracionSubeUnaFotoQueQuedaEnElDetalle() throws Exception {
    HttpResponse<String> respuesta =
        escenario.subir(
            "/donaciones/" + fideos + "/fotos",
            List.of(new Archivo("fotos", "deposito.png", "image/png", EscenarioHttp.png())),
            admin);

    assertEquals(302, respuesta.statusCode(), respuesta.body());
    assertEquals(
        "/donaciones/" + fideos + "?ok=foto", respuesta.headers().firstValue("Location").get());
    String detalle = escenario.get("/donaciones/" + fideos + "?ok=foto", admin).body();
    assertTrue(detalle.contains("Agregamos la foto a la donación."), detalle);
    assertTrue(
        Pattern.compile("src=\"/fotos/" + fideos + "-[a-z0-9-]+\\.png\"").matcher(detalle).find(),
        detalle);
  }

  @Test
  void unArchivoQueNoEsImagenDa400YNoAgregaFotos() throws Exception {
    HttpResponse<String> respuesta =
        escenario.subir(
            "/donaciones/" + fideos + "/fotos",
            List.of(
                new Archivo(
                    "fotos", "nota.png", "image/png", "hola".getBytes(StandardCharsets.UTF_8))),
            admin);

    assertEquals(400, respuesta.statusCode());
    assertTrue(respuesta.body().contains("no es JPG, PNG ni WebP"), respuesta.body());
    assertFalse(fotoEnDetalle(fideos));

    HttpResponse<String> vacio =
        escenario.subir("/donaciones/" + fideos + "/fotos", List.of(), admin);
    assertEquals(400, vacio.statusCode());
    assertTrue(vacio.body().contains("Elegí una foto para subir."), vacio.body());
    assertFalse(fotoEnDetalle(fideos));
  }

  // --- Eliminación ---

  @Test
  void eliminarUnaDonacionEnDepositoLaBorraConSuPropuesta() throws Exception {
    assertEquals(
        201,
        escenario
            .json("POST", "/api/v1/donaciones/" + fideos + "/propuesta-asignacion", null, admin)
            .statusCode(),
        "la donación tiene una propuesta pendiente");

    HttpResponse<String> respuesta =
        escenario.formulario("/donaciones/" + fideos + "/eliminar", Map.of(), admin);

    assertEquals(302, respuesta.statusCode(), respuesta.body());
    assertEquals("/donaciones?ok=eliminada", respuesta.headers().firstValue("Location").get());
    assertTrue(
        escenario
            .get("/donaciones?ok=eliminada", admin)
            .body()
            .contains("Eliminamos la donación."));
    assertEquals(404, escenario.get("/donaciones/" + fideos, admin).statusCode());
  }

  @Test
  void eliminarFueraDelDepositoDa400YLaDonacionSigue() throws Exception {
    HttpResponse<String> respuesta =
        escenario.formulario("/donaciones/" + polenta + "/eliminar", Map.of(), admin);

    assertEquals(400, respuesta.statusCode());
    assertTrue(
        respuesta.body().contains("Sólo se puede eliminar una donación en depósito."),
        respuesta.body());
    assertEquals(200, escenario.get("/donaciones/" + polenta, admin).statusCode());
    assertEquals("ASIGNACION_REALIZADA", escenario.estado(polenta));
  }

  // --- Acceso ---

  @Test
  void laDonanteYLaEntidadReciben403YNadaCambia() throws Exception {
    for (String cookie : new String[] {cookieSofia, cookieComedor}) {
      assertEquals(
          403, estado(polenta, "LISTA_PARA_ENTREGAR", "", "", cookie).statusCode(), cookie);
      assertEquals(
          403,
          escenario
              .subir(
                  "/donaciones/" + polenta + "/fotos",
                  List.of(new Archivo("fotos", "f.png", "image/png", EscenarioHttp.png())),
                  cookie)
              .statusCode());
      assertEquals(
          403,
          escenario
              .formulario("/donaciones/" + fideos + "/eliminar", Map.of(), cookie)
              .statusCode());
    }
    assertEquals("ASIGNACION_REALIZADA", escenario.estado(polenta));
    assertFalse(fotoEnDetalle(polenta));
    assertEquals("EN_DEPOSITO", escenario.estado(fideos));
  }

  @Test
  void unIdInexistenteOMalFormadoDa404() throws Exception {
    for (String id : new String[] {UUID.randomUUID().toString(), "no-es-un-id"}) {
      assertEquals(
          404,
          escenario
              .formulario("/donaciones/" + id + "/estado", Map.of("estado", "VENCIDA"), admin)
              .statusCode(),
          id);
      assertEquals(
          404,
          escenario
              .subir(
                  "/donaciones/" + id + "/fotos",
                  List.of(new Archivo("fotos", "f.png", "image/png", EscenarioHttp.png())),
                  admin)
              .statusCode(),
          id);
      assertEquals(
          404,
          escenario.formulario("/donaciones/" + id + "/eliminar", Map.of(), admin).statusCode(),
          id);
    }
  }

  private HttpResponse<String> estado(
      UUID donacion, String estado, String camion, String justificacion, String cookie)
      throws Exception {
    return escenario.formulario(
        "/donaciones/" + donacion + "/estado",
        Map.of("estado", estado, "camion", camion, "justificacion", justificacion),
        cookie);
  }

  /** Los valores del select de estados del formulario de la administración, en orden. */
  private static List<String> opciones(String html) {
    int inicio = html.indexOf("name=\"estado\"");
    assertTrue(inicio > 0, "falta el select de estados");
    String select = html.substring(inicio, html.indexOf("</select>", inicio));
    return Pattern.compile("<option value=\"([A-Z_]+)\"")
        .matcher(select)
        .results()
        .map(m -> m.group(1))
        .toList();
  }

  private boolean fotoEnDetalle(UUID donacion) throws Exception {
    return escenario.get("/donaciones/" + donacion, admin).body().contains("src=\"/fotos/");
  }
}
