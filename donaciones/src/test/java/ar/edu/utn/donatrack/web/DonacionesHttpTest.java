package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionCamion;
import ar.edu.utn.donatrack.domain.ubicacion.Coordenadas;
import ar.edu.utn.donatrack.domain.ubicacion.UbicadorEntidades;
import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import ar.edu.utn.donatrack.testsupport.FlotaEnMemoria;
import com.fasterxml.jackson.databind.JsonNode;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code /donaciones} y {@code /donaciones/{id}}: una sola ruta por recurso, el alcance sale de la
 * sesión. La donante ve las suyas, la entidad su historial y la administración todas. Lo ajeno da
 * 404 para no revelar que existe.
 */
class DonacionesHttpTest {
  private static final Pattern FECHA_HORA = Pattern.compile("\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}");

  private Javalin app;
  private EscenarioHttp escenario;
  private String cookieSofia;
  private String cookieComedor;
  private String admin;
  // De Sofía: arroz en camino al comedor; fideos todavía en depósito.
  private UUID arroz;
  private UUID fideos;
  // De Lucía: polenta asignada al comedor; lentejas asignadas a otra entidad.
  private UUID polenta;
  private UUID lentejas;

  @BeforeEach
  void start() throws Exception {
    app =
        ApiDePrueba.crear(
                Clock.systemUTC(),
                patente ->
                    EscenarioHttp.PATENTE.equals(patente)
                        ? Optional.of(
                            new PosicionCamion(
                                patente, new Coordenadas(-34.62, -58.44), "2026-11-06T10:15:00"))
                        : Optional.empty(),
                new FlotaEnMemoria())
            .start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    UUID sofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    UUID lucia = escenario.crearDonante("Lucía", "30999888", "lucia@example.org");
    long comedor = escenario.crearEntidad("Comedor Los Pibes");
    long hogar = escenario.crearEntidad("Hogar Sur");
    escenario.crearNecesidad(comedor, "Arroz");
    escenario.crearNecesidad(comedor, "Polenta");
    escenario.crearNecesidad(hogar, "Lentejas");
    cookieSofia = escenario.sesionDeDonante(sofia, "sofia@example.org");
    cookieComedor = escenario.sesionDeEntidad(comedor, "comedor@example.org");
    admin = escenario.admin();

    arroz = escenario.crearDonacion(sofia, "Arroz");
    fideos = escenario.crearDonacion(sofia, "Fideos");
    polenta = escenario.crearDonacion(lucia, "Polenta");
    lentejas = escenario.crearDonacion(lucia, "Lentejas");
    escenario.llevarATraslado(arroz, comedor);
    escenario.asignar(polenta, comedor);
    escenario.asignar(lentejas, hogar);
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  // --- Listado ---

  @Test
  void laDonanteVeSoloLasSuyasConEnlaceAlDetalle() throws Exception {
    HttpResponse<String> pagina = escenario.get("/donaciones", cookieSofia);

    assertEquals(200, pagina.statusCode());
    String html = pagina.body();
    assertTrue(html.contains("10 kilogramos de Arroz"), html);
    assertTrue(html.contains("10 kilogramos de Fideos"));
    assertFalse(html.contains("de Polenta"), "no ve donaciones de otra persona");
    assertFalse(html.contains("de Lentejas"));
    assertTrue(html.contains("href=\"/donaciones/" + arroz + "\""));
    assertTrue(html.contains("action=\"/donaciones\""), "los filtros vuelven a /donaciones");
  }

  @Test
  void laDonanteSigueFiltrandoPorEstadoCategoriaYSubcategoria() throws Exception {
    String enCamino = escenario.get("/donaciones?estado=EN_TRASLADO", cookieSofia).body();
    assertTrue(enCamino.contains("10 kilogramos de Arroz"));
    assertFalse(enCamino.contains("10 kilogramos de Fideos"));

    String porSubcategoria = escenario.get("/donaciones?subcategoria=Fideos", cookieSofia).body();
    assertTrue(porSubcategoria.contains("10 kilogramos de Fideos"));
    assertFalse(porSubcategoria.contains("10 kilogramos de Arroz"));

    String vestimenta = escenario.get("/donaciones?categoria=VESTIMENTA", cookieSofia).body();
    assertTrue(vestimenta.contains("Ninguna donación coincide"));
  }

  @Test
  void laEntidadVeSoloSuHistorial() throws Exception {
    HttpResponse<String> pagina = escenario.get("/donaciones", cookieComedor);

    assertEquals(200, pagina.statusCode());
    String html = pagina.body();
    assertTrue(html.contains("10 kilogramos de Arroz"), html);
    assertTrue(html.contains("10 kilogramos de Polenta"));
    assertFalse(html.contains("de Fideos"), "sin asignar no es de su historial");
    assertFalse(html.contains("de Lentejas"), "la de otra entidad tampoco");
    assertFalse(html.contains("Sofía") || html.contains("Lucía"), "no ve a quién donó");
  }

  @Test
  void laAdministracionVeTodasYFiltraPorEstado() throws Exception {
    String todas = escenario.get("/donaciones", admin).body();
    for (String bien : new String[] {"Arroz", "Fideos", "Polenta", "Lentejas"}) {
      assertTrue(todas.contains("10 kilogramos de " + bien), bien);
    }

    String asignadas = escenario.get("/donaciones?estado=ASIGNACION_REALIZADA", admin).body();
    assertTrue(asignadas.contains("10 kilogramos de Polenta"));
    assertTrue(asignadas.contains("10 kilogramos de Lentejas"));
    assertFalse(asignadas.contains("10 kilogramos de Arroz"));
    assertFalse(asignadas.contains("10 kilogramos de Fideos"));
  }

  @Test
  void sinSesionElListadoYElDetalleLlevanAlLogin() throws Exception {
    for (String ruta : new String[] {"/donaciones", "/donaciones/" + arroz}) {
      HttpResponse<String> respuesta = escenario.get(ruta, "");
      assertEquals(302, respuesta.statusCode(), ruta);
      assertEquals("/login", respuesta.headers().firstValue("Location").orElse(""), ruta);
    }
  }

  @Test
  void laRutaViejaDeLaDonanteYaNoExiste() throws Exception {
    assertEquals(404, escenario.get("/donante/donaciones", cookieSofia).statusCode());
  }

  // --- Detalle ---

  @Test
  void laDonanteVeElDetalleConBienesHistorialYMapaDeSeguimiento() throws Exception {
    HttpResponse<String> pagina = escenario.get("/donaciones/" + arroz, cookieSofia);

    assertEquals(200, pagina.statusCode());
    String html = pagina.body();
    assertTrue(html.contains("10 kilogramos de Arroz"), html);
    assertTrue(html.contains("Comedor Los Pibes"));
    // El historial registra cada transición desde el depósito, en orden.
    int asignada = html.indexOf(">Asignada<");
    int lista = html.indexOf(">Lista para entregar<");
    int enCamino = html.lastIndexOf(">En camino<");
    assertTrue(asignada > 0 && asignada < lista && lista < enCamino, html);
    assertTrue(FECHA_HORA.matcher(html).find(), "fechas del historial con dd/MM/yyyy HH:mm");
    assertTrue(html.contains("data-mapa=\"seguimiento\""));
    assertTrue(html.contains("data-fuente=\"/donaciones/" + arroz + "/posiciones\""));
    assertTrue(html.contains("/mapas.js"));
    assertFalse(html.contains("Sofía Pérez"), "el nombre de la donante solo lo ve la admin");
  }

  @Test
  void elDetalleSinTrasladoNoMuestraElMapa() throws Exception {
    HttpResponse<String> pagina = escenario.get("/donaciones/" + fideos, cookieSofia);

    assertEquals(200, pagina.statusCode());
    assertTrue(pagina.body().contains("10 kilogramos de Fideos"));
    assertTrue(pagina.body().contains("En depósito"));
    assertFalse(pagina.body().contains("data-mapa="));
  }

  @Test
  void laEntidadVeElDetalleDeLoQueLeAsignaronConSusFotos() throws Exception {
    HttpResponse<String> foto =
        escenario.json(
            "POST",
            "/api/v1/donaciones/" + polenta + "/fotos",
            "{\"url\":\"https://example.org/polenta.jpg\"}",
            cookieComedor);
    assertEquals(201, foto.statusCode(), foto.body());

    HttpResponse<String> pagina = escenario.get("/donaciones/" + polenta, cookieComedor);

    assertEquals(200, pagina.statusCode());
    String html = pagina.body();
    assertTrue(html.contains("10 kilogramos de Polenta"), html);
    assertTrue(html.contains("Asignada"));
    assertTrue(html.contains("src=\"https://example.org/polenta.jpg\""));
    assertFalse(html.contains("Lucía Pérez"), "la entidad no ve a la donante");
  }

  @Test
  void laAdministracionVeCualquierDetalleConLaDonante() throws Exception {
    HttpResponse<String> pagina = escenario.get("/donaciones/" + lentejas, admin);

    assertEquals(200, pagina.statusCode());
    String html = pagina.body();
    assertTrue(html.contains("10 kilogramos de Lentejas"), html);
    assertTrue(html.contains("Hogar Sur"));
    assertTrue(html.contains("Lucía Pérez"));
  }

  @Test
  void unaDonacionAjenaOInexistenteDa404() throws Exception {
    assertEquals(404, escenario.get("/donaciones/" + polenta, cookieSofia).statusCode());
    assertEquals(404, escenario.get("/donaciones/" + fideos, cookieComedor).statusCode());
    assertEquals(404, escenario.get("/donaciones/" + lentejas, cookieComedor).statusCode());
    assertEquals(404, escenario.get("/donaciones/" + UUID.randomUUID(), admin).statusCode());
    assertEquals(404, escenario.get("/donaciones/no-es-un-id", cookieSofia).statusCode());
  }

  // --- Posiciones del mapa del detalle ---

  @Test
  void lasPosicionesDelDetalleTraenElCamionYElDestino() throws Exception {
    new UbicadorEntidades(
            new BeneficiariosRepository(), direccion -> Optional.of(ApiDePrueba.UBICACION), 0)
        .ubicarPendientes();

    for (String cookie : new String[] {cookieSofia, cookieComedor, admin}) {
      HttpResponse<String> respuesta =
          escenario.get("/donaciones/" + arroz + "/posiciones", cookie);
      assertEquals(200, respuesta.statusCode());
      JsonNode entregas = escenario.leer(respuesta);
      assertEquals(1, entregas.size());
      JsonNode entrega = entregas.get(0);
      assertEquals(arroz.toString(), entrega.get("donacion").asText());
      assertEquals(EscenarioHttp.PATENTE, entrega.get("camion").asText());
      assertEquals(-34.62, entrega.get("posicion").get("latitud").asDouble());
      assertEquals(-58.44, entrega.get("posicion").get("longitud").asDouble());
      assertEquals("06/11/2026 10:15", entrega.get("actualizadaEn").asText());
      assertEquals("Comedor Los Pibes", entrega.get("entidad").asText());
      assertEquals(
          ApiDePrueba.UBICACION.latitud(), entrega.get("destino").get("latitud").asDouble());
      assertEquals(
          ApiDePrueba.UBICACION.longitud(), entrega.get("destino").get("longitud").asDouble());
    }
  }

  @Test
  void lasPosicionesDeUnaDonacionAjenaDan404() throws Exception {
    assertEquals(
        404, escenario.get("/donaciones/" + polenta + "/posiciones", cookieSofia).statusCode());
    assertEquals(
        404, escenario.get("/donaciones/" + fideos + "/posiciones", cookieComedor).statusCode());
    assertEquals(404, escenario.get("/donaciones/x/posiciones", cookieSofia).statusCode());
  }
}
