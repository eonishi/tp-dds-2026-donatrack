package ar.edu.utn.donatrack.domain.flota;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.seguimiento.LogisticaNoDisponibleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.javalin.Javalin;
import java.net.http.HttpClient;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Las rutas de logística vistas desde donaciones, contra un logística simulado. */
class FlotaLogisticaGraphqlRutasTest {
  private static final String RUTAS =
      "{\"data\":{\"rutas\":[{\"id\":\"7\",\"enCurso\":false,\"camion\":{\"patente\":\"AF123ZZ\"},"
          + "\"destinos\":[{\"direccion\":\"Av. Siempre Viva 742\",\"donaciones\":[\"a\",\"b\"]},"
          + "{\"direccion\":\"Calle Falsa 123\",\"donaciones\":[\"c\"]}]}]}}";

  private final ObjectMapper mapper = new ObjectMapper();
  private final AtomicReference<String> cookieRecibida = new AtomicReference<>();
  private final AtomicReference<JsonNode> pedidoRecibido = new AtomicReference<>();
  private final AtomicReference<Integer> estado = new AtomicReference<>(200);
  private final AtomicReference<String> respuesta = new AtomicReference<>(RUTAS);
  private Javalin logistica;
  private FlotaLogisticaGraphql flota;

  @BeforeEach
  void start() {
    logistica =
        Javalin.create()
            .post(
                "/logistica/graphql",
                ctx -> {
                  cookieRecibida.set(ctx.header("Cookie"));
                  pedidoRecibido.set(mapper.readTree(ctx.body()));
                  ctx.status(estado.get()).contentType("application/json").result(respuesta.get());
                })
            .start(0);
    flota =
        new FlotaLogisticaGraphql(
            "http://localhost:" + logistica.port(), HttpClient.newHttpClient());
  }

  @AfterEach
  void stop() {
    logistica.stop();
  }

  @Test
  void listaLasRutasConSuCamionDestinosYDonacionesUsandoLaSesionDeLaPersona() {
    List<Ruta> rutas = flota.rutas("token-admin");

    assertEquals(1, rutas.size());
    Ruta ruta = rutas.get(0);
    assertEquals("7", ruta.getId());
    assertEquals("AF123ZZ", ruta.getPatente());
    assertFalse(ruta.isEnCurso());
    assertEquals(List.of("Av. Siempre Viva 742", "Calle Falsa 123"), ruta.getDirecciones());
    assertEquals(3, ruta.getDonaciones());
    assertEquals("access_token=token-admin", cookieRecibida.get());
  }

  @Test
  void iniciarUnaRutaMandaLaMutacionConSuIdYDevuelveLaRutaEnCurso() {
    respuesta.set(
        "{\"data\":{\"iniciarRuta\":{\"id\":\"7\",\"enCurso\":true,"
            + "\"camion\":{\"patente\":\"AF123ZZ\"},\"destinos\":[]}}}");

    Ruta ruta = flota.iniciarRuta("token-admin", "7");

    assertTrue(ruta.isEnCurso());
    assertTrue(pedidoRecibido.get().path("query").asText().contains("iniciarRuta(id: $id)"));
    assertEquals("7", pedidoRecibido.get().path("variables").path("id").asText());
    assertEquals("access_token=token-admin", cookieRecibida.get());
  }

  @Test
  void finalizarUnaRutaMandaLaMutacionConSuId() {
    respuesta.set(
        "{\"data\":{\"finalizarRuta\":{\"id\":\"7\",\"enCurso\":false,"
            + "\"camion\":{\"patente\":\"AF123ZZ\"},\"destinos\":[]}}}");

    Ruta ruta = flota.finalizarRuta("token-admin", "7");

    assertFalse(ruta.isEnCurso());
    assertTrue(pedidoRecibido.get().path("query").asText().contains("finalizarRuta(id: $id)"));
    assertEquals("7", pedidoRecibido.get().path("variables").path("id").asText());
  }

  @Test
  void unErrorDeNegocioDeLogisticaLlegaConSuMensaje() {
    respuesta.set("{\"data\":null,\"errors\":[{\"message\":\"La ruta ya está en curso\"}]}");

    IllegalArgumentException error =
        assertThrows(IllegalArgumentException.class, () -> flota.iniciarRuta("token-admin", "7"));
    assertEquals("La ruta ya está en curso", error.getMessage());
  }

  @Test
  void unaSesionRechazadaPideVolverAIngresar() {
    estado.set(401);

    IllegalArgumentException error =
        assertThrows(IllegalArgumentException.class, () -> flota.rutas("vencido"));
    assertEquals("Logística no aceptó tu sesión. Volvé a ingresar.", error.getMessage());
  }

  @Test
  void unaFallaDeLogisticaSeInformaComoNoDisponible() {
    estado.set(500);

    assertThrows(LogisticaNoDisponibleException.class, () -> flota.finalizarRuta("t", "7"));
  }
}
