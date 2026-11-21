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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Vistas de la persona donante (#46, #49, #50) y de la entidad beneficiaria (#51, #54, #55), más el
 * mapa público de entregas (#43).
 */
class VistasDonanteYEntidadHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private UUID sofia;
  private long comedor;
  private String cookieSofia;
  private String cookieComedor;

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
    sofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    comedor = escenario.crearEntidad("Comedor Los Pibes");
    escenario.crearNecesidad(comedor, "Arroz");
    escenario.crearNecesidad(comedor, "Fideos");
    cookieSofia = escenario.sesionDeDonante(sofia, "sofia@example.org");
    cookieComedor = escenario.sesionDeEntidad(comedor, "comedor@example.org");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  // --- Persona donante ---

  @Test
  void laDonanteFiltraSusDonacionesPorEstadoYSubcategoria() throws Exception {
    UUID arroz = escenario.crearDonacion(sofia, "Arroz");
    escenario.crearDonacion(sofia, "Fideos");
    escenario.llevarATraslado(arroz, comedor);

    String todas = escenario.get("/donaciones", cookieSofia).body();
    assertTrue(
        todas.contains("10 kilogramos de Arroz") && todas.contains("10 kilogramos de Fideos"));

    String enCamino = escenario.get("/donaciones?estado=EN_TRASLADO", cookieSofia).body();
    assertTrue(enCamino.contains("Arroz"));
    assertFalse(enCamino.contains("10 kilogramos de Fideos"));
    assertTrue(enCamino.contains("Ver el detalle y el camión en el mapa"));

    String fideos = escenario.get("/donaciones?subcategoria=Fideos", cookieSofia).body();
    assertTrue(fideos.contains("10 kilogramos de Fideos"));
    assertFalse(fideos.contains("10 kilogramos de Arroz"));

    String vestimenta = escenario.get("/donaciones?categoria=VESTIMENTA", cookieSofia).body();
    assertTrue(vestimenta.contains("Ninguna donación coincide"));
  }

  @Test
  void laDonanteNoVeDonacionesAjenas() throws Exception {
    UUID otra = escenario.crearDonante("Lucía", "30999888", "lucia@example.org");
    escenario.crearDonacion(otra, "Fideos");

    String html = escenario.get("/donaciones", cookieSofia).body();

    assertFalse(html.contains("Fideos</li>"));
    assertTrue(html.contains("Todavía no registramos donaciones tuyas"));
  }

  @Test
  void laDonanteSigueElCamionConSuUbicacionYElDestino() throws Exception {
    UUID arroz = escenario.crearDonacion(sofia, "Arroz");
    escenario.llevarATraslado(arroz, comedor);
    new UbicadorEntidades(
            new BeneficiariosRepository(), direccion -> Optional.of(ApiDePrueba.UBICACION), 0)
        .ubicarPendientes();

    HttpResponse<String> pagina = escenario.get("/seguimiento", cookieSofia);
    assertEquals(200, pagina.statusCode());
    assertTrue(pagina.body().contains("data-mapa=\"seguimiento\""));
    assertTrue(pagina.body().contains("Camión " + EscenarioHttp.PATENTE));

    JsonNode entregas = escenario.leer(escenario.get("/seguimiento/posiciones", cookieSofia));
    assertEquals(1, entregas.size());
    JsonNode entrega = entregas.get(0);
    assertEquals(EscenarioHttp.PATENTE, entrega.get("camion").asText());
    assertEquals(-34.62, entrega.get("posicion").get("latitud").asDouble());
    assertEquals(-58.44, entrega.get("posicion").get("longitud").asDouble());
    assertEquals("06/11/2026 10:15", entrega.get("actualizadaEn").asText());
    assertEquals(ApiDePrueba.UBICACION.latitud(), entrega.get("destino").get("latitud").asDouble());
    assertEquals(
        ApiDePrueba.UBICACION.longitud(), entrega.get("destino").get("longitud").asDouble());
    assertFalse(entrega.has("latitud") || entrega.has("destinoLatitud"), "sin campos planos");
    assertEquals("Comedor Los Pibes", entrega.get("entidad").asText());
  }

  @Test
  void laDonanteVeSusAvisosYSeMarcanLeidos() throws Exception {
    UUID arroz = escenario.crearDonacion(sofia, "Arroz");
    escenario.asignar(arroz, comedor);

    String primera = escenario.get("/notificaciones", cookieSofia).body();
    assertTrue(primera.contains("Tu donación ha sido asignada a Comedor Los Pibes."));
    assertTrue(primera.contains(">Nuevo<"));

    String segunda = escenario.get("/notificaciones", cookieSofia).body();
    assertTrue(segunda.contains("Tu donación ha sido asignada"));
    assertFalse(segunda.contains(">Nuevo<"), "al volver ya están leídos");
  }

  // --- Entidad beneficiaria ---

  @Test
  void laEntidadVeSusAvisosYSigueLoQueVaARecibir() throws Exception {
    UUID arroz = escenario.crearDonacion(sofia, "Arroz");
    escenario.llevarATraslado(arroz, comedor);

    assertTrue(
        escenario
            .get("/notificaciones", cookieComedor)
            .body()
            .contains("Se ha asignado una donación a tu entidad."));
    JsonNode entregas = escenario.leer(escenario.get("/seguimiento/posiciones", cookieComedor));
    assertEquals(1, entregas.size());
    assertEquals(EscenarioHttp.PATENTE, entregas.get(0).get("camion").asText());
  }

  @Test
  void cadaRolSoloEntraASusVistas() throws Exception {
    assertEquals(403, escenario.get("/necesidades", cookieSofia).statusCode());
    assertEquals(403, escenario.get("/vencidas", cookieSofia).statusCode());
    assertEquals(302, escenario.get("/seguimiento", "").statusCode());
  }

  // --- Mapa público (#43) ---

  @Test
  void elMapaPublicoMuestraLasEntregasPorEntidadSinDatosDeLaDonante() throws Exception {
    UUID arroz = escenario.crearDonacion(sofia, "Arroz");
    escenario.llevarATraslado(arroz, comedor);
    assertEquals(
        200,
        escenario
            .json(
                "PATCH",
                "/api/v1/donaciones/" + arroz + "/estado",
                "{\"estado\":\"ENTREGADA\"}",
                escenario.admin())
            .statusCode());

    assertEquals(0, escenario.leer(escenario.get("/entregas/mapa", "")).size(), "sin ubicar aún");
    new UbicadorEntidades(
            new BeneficiariosRepository(), direccion -> Optional.of(ApiDePrueba.UBICACION), 0)
        .ubicarPendientes();

    HttpResponse<String> mapa = escenario.get("/entregas/mapa", "");
    JsonNode marcadores = escenario.leer(mapa);
    assertEquals(1, marcadores.size());
    assertEquals("Comedor Los Pibes", marcadores.get(0).get("entidad").asText());
    JsonNode ubicacion = marcadores.get(0).get("ubicacion");
    assertEquals(ApiDePrueba.UBICACION.latitud(), ubicacion.get("latitud").asDouble());
    assertEquals(ApiDePrueba.UBICACION.longitud(), ubicacion.get("longitud").asDouble());
    assertFalse(marcadores.get(0).has("latitud"), "sin campos planos");
    assertEquals(
        "10 kilogramos de Arroz",
        marcadores.get(0).get("entregas").get(0).get("bienes").get(0).asText());
    assertFalse(mapa.body().contains("sofia") || mapa.body().contains("30111222"));
    assertTrue(escenario.get("/entregas", "").body().contains("data-mapa=\"entregas\""));
  }
}
