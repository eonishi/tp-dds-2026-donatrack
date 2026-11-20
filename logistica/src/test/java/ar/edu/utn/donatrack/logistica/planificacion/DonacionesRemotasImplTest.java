package ar.edu.utn.donatrack.logistica.planificacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ar.edu.utn.donatrack.logistica.monitoreo.Coordenadas;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Flow;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DonacionesRemotasImplTest {
  @Test
  void inicioTrasladoUsaApiV1YEnviaLaPatenteComoIdCamion() throws Exception {
    HttpClient client = mock(HttpClient.class);
    HttpResponse<String> response = mock(HttpResponse.class);
    doReturn(200).when(response).statusCode();
    doReturn("").when(response).body();
    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    doReturn(response).when(client).send(request.capture(), any());
    DonacionesRemotasImpl remotas =
        new DonacionesRemotasImpl("http://donaciones", "api-key", client, new ObjectMapper());

    remotas.notificarInicioTraslado(
        List.of(UUID.fromString("11111111-1111-1111-1111-111111111111")), "AB123CD");

    assertEquals("http://donaciones/api/v1/donaciones/estado", request.getValue().uri().toString());
    String body = body(request.getValue());
    assertTrue(body.contains("\"idCamion\":\"AB123CD\""));
    assertTrue(body.contains("\"estado\":\"EN_TRASLADO\""), body);
    assertFalse(body.contains("nuevoEstado"), body);
    assertFalse(body.contains("https://mapa.donatrack.org"));
    assertFalse(request.getValue().uri().toString().contains("/api/donaciones/"));
  }

  @Test
  void listaParaEntregarEnviaElCampoEstadoSinCamion() throws Exception {
    HttpClient client = mock(HttpClient.class);
    HttpResponse<String> response = mock(HttpResponse.class);
    doReturn(200).when(response).statusCode();
    doReturn("").when(response).body();
    ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
    doReturn(response).when(client).send(request.capture(), any());
    DonacionesRemotasImpl remotas =
        new DonacionesRemotasImpl("http://donaciones", "api-key", client, new ObjectMapper());

    remotas.notificarListaParaEntregar(
        List.of(UUID.fromString("11111111-1111-1111-1111-111111111111")));

    assertEquals("http://donaciones/api/v1/donaciones/estado", request.getValue().uri().toString());
    assertEquals("PATCH", request.getValue().method());
    JsonNode payload = new ObjectMapper().readTree(body(request.getValue()));
    assertEquals(1, payload.size());
    assertEquals("11111111-1111-1111-1111-111111111111", payload.get(0).get("idDonacion").asText());
    assertEquals("LISTA_PARA_ENTREGAR", payload.get(0).get("estado").asText());
    assertFalse(payload.get(0).has("nuevoEstado"));
    assertFalse(payload.get(0).has("idCamion"));
  }

  private static final UUID DONACION_1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final UUID DONACION_2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
  private static final UUID DONACION_3 = UUID.fromString("33333333-3333-3333-3333-333333333333");

  private static final String ENTIDAD_45 =
      """
      {"id":45,"razonSocial":"Comedor Mitre","direccion":"Av. Mitre 750","telefono":"1111111111","correos":[],"necesidades":[],"coordenadas":{"latitud":-34.662,"longitud":-58.365}}
      """;
  private static final String ENTIDAD_46 =
      """
      {"id":46,"razonSocial":"Comedor Falsa","direccion":"Calle Falsa 123","telefono":"2222222222","correos":[],"necesidades":[],"coordenadas":{"latitud":-34.6,"longitud":-58.4}}
      """;

  /** Cliente HTTP falso que responde según la URI pedida y registra cada pedido. */
  private record ClienteFalso(HttpClient client, List<HttpRequest> pedidos) {}

  private static ClienteFalso clienteQueResponde(Map<String, HttpResponse<String>> respuestas)
      throws Exception {
    HttpClient client = mock(HttpClient.class);
    List<HttpRequest> pedidos = new java.util.ArrayList<>();
    doAnswer(
            invocation -> {
              HttpRequest pedido = invocation.getArgument(0);
              pedidos.add(pedido);
              HttpResponse<String> respuesta = respuestas.get(pedido.uri().toString());
              if (respuesta == null) {
                throw new AssertionError("URI inesperada: " + pedido.uri());
              }
              return respuesta;
            })
        .when(client)
        .send(any(), any());
    return new ClienteFalso(client, pedidos);
  }

  @SuppressWarnings("unchecked")
  private static HttpResponse<String> respuesta(int estado, String cuerpo) {
    HttpResponse<String> response = mock(HttpResponse.class);
    doReturn(estado).when(response).statusCode();
    doReturn(cuerpo).when(response).body();
    return response;
  }

  private static DonacionesRemotasImpl remotas(HttpClient client) {
    return new DonacionesRemotasImpl("http://donaciones", "api-key", client, new ObjectMapper());
  }

  @Test
  void listarMapeaIdYEntidadDeDonacionResponseEIgnoraElResto() throws Exception {
    String cuerpo =
        """
        [
          {
            "id": "11111111-1111-1111-1111-111111111111",
            "donanteId": 7,
            "entidadBeneficiariaId": 45,
            "estado": "ASIGNACION_REALIZADA",
            "bienes": [{"descripcion": "Arroz", "cantidad": 3, "categoria": "ALIMENTOS"}],
            "fotos": ["https://fotos/1.jpg"],
            "campoDesconocido": {"anidado": true}
          },
          {
            "id": "22222222-2222-2222-2222-222222222222",
            "donanteId": 8,
            "entidadBeneficiariaId": 46,
            "estado": "ASIGNACION_REALIZADA",
            "bienes": [],
            "fotos": []
          }
        ]
        """;
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/donaciones?estado=ASIGNACION_REALIZADA",
                respuesta(200, cuerpo)));

    List<DonacionAsignada> asignadas = remotas(falso.client()).listarEnAsignacionRealizada();

    assertEquals(
        List.of(new DonacionAsignada(DONACION_1, 45L), new DonacionAsignada(DONACION_2, 46L)),
        asignadas);
    assertEquals(1, falso.pedidos().size());
    assertEquals("api-key", falso.pedidos().get(0).headers().firstValue("Authorization").orElse(""));
  }

  @Test
  void listarSalteaLasDonacionesSinEntidadBeneficiaria() throws Exception {
    String cuerpo =
        """
        [
          {"id": "11111111-1111-1111-1111-111111111111", "entidadBeneficiariaId": null},
          {"id": "22222222-2222-2222-2222-222222222222", "entidadBeneficiariaId": 46}
        ]
        """;
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/donaciones?estado=ASIGNACION_REALIZADA",
                respuesta(200, cuerpo)));

    List<DonacionAsignada> asignadas = remotas(falso.client()).listarEnAsignacionRealizada();

    assertEquals(List.of(new DonacionAsignada(DONACION_2, 46L)), asignadas);
  }

  @Test
  void listarConJsonInvalidoConservaLaCausa() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/donaciones?estado=ASIGNACION_REALIZADA",
                respuesta(200, "{esto no es json")));

    RuntimeException ex =
        assertThrows(
            RuntimeException.class, () -> remotas(falso.client()).listarEnAsignacionRealizada());

    assertNotNull(ex.getCause(), "debe conservar la causa");
    assertInstanceOf(JsonProcessingException.class, ex.getCause());
  }

  @Test
  void listarConErrorHttpLanzaRuntimeExceptionConElDetalle() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/donaciones?estado=ASIGNACION_REALIZADA",
                respuesta(401, "{\"detail\":\"no autorizado\"}")));

    RuntimeException ex =
        assertThrows(
            RuntimeException.class, () -> remotas(falso.client()).listarEnAsignacionRealizada());

    assertTrue(ex.getMessage().contains("Error HTTP 401"), ex.getMessage());
    assertTrue(ex.getMessage().contains("no autorizado"), ex.getMessage());
  }

  @Test
  void ubicarHaceUnaSolaConsultaPorEntidadRepetida() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/beneficiarias/45", respuesta(200, ENTIDAD_45),
                "http://donaciones/api/v1/beneficiarias/46",
                    respuesta(200, ENTIDAD_46)));

    List<DonacionPlanificable> planificables =
        remotas(falso.client())
            .ubicar(
                List.of(
                    new DonacionAsignada(DONACION_1, 45L),
                    new DonacionAsignada(DONACION_2, 46L),
                    new DonacionAsignada(DONACION_3, 45L)));

    verify(falso.client(), times(2)).send(any(), any());
    assertEquals(
        List.of(
            "http://donaciones/api/v1/beneficiarias/45",
            "http://donaciones/api/v1/beneficiarias/46"),
        falso.pedidos().stream().map(p -> p.uri().toString()).sorted().toList());
    for (HttpRequest pedido : falso.pedidos()) {
      assertEquals("GET", pedido.method());
      assertEquals("api-key", pedido.headers().firstValue("Authorization").orElse(""));
    }
    assertEquals(
        List.of(
            new DonacionPlanificable(
                DONACION_1, 45L, "Av. Mitre 750", new Coordenadas(-34.662, -58.365)),
            new DonacionPlanificable(
                DONACION_2, 46L, "Calle Falsa 123", new Coordenadas(-34.6, -58.4)),
            new DonacionPlanificable(
                DONACION_3, 45L, "Av. Mitre 750", new Coordenadas(-34.662, -58.365))),
        planificables);
  }

  @Test
  void ubicarSalteaLaEntidadSinCoordenadasYSigueConLasDemas() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/beneficiarias/45",
                    respuesta(200, "{\"id\":45,\"direccion\":\"Av. Mitre 750\",\"coordenadas\":null}"),
                "http://donaciones/api/v1/beneficiarias/46",
                    respuesta(200, ENTIDAD_46)));

    List<DonacionPlanificable> planificables =
        remotas(falso.client())
            .ubicar(
                List.of(
                    new DonacionAsignada(DONACION_1, 45L), new DonacionAsignada(DONACION_2, 46L)));

    assertEquals(
        List.of(
            new DonacionPlanificable(
                DONACION_2, 46L, "Calle Falsa 123", new Coordenadas(-34.6, -58.4))),
        planificables);
  }

  @Test
  void ubicarSalteaLaEntidadSinDireccion() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/beneficiarias/45",
                    respuesta(
                        200,
                        "{\"id\":45,\"direccion\":\"  \","
                            + "\"coordenadas\":{\"latitud\":-34.662,\"longitud\":-58.365}}"),
                "http://donaciones/api/v1/beneficiarias/47",
                    respuesta(
                        200,
                        "{\"id\":47,\"direccion\":null,"
                            + "\"coordenadas\":{\"latitud\":-34.662,\"longitud\":-58.365}}"),
                "http://donaciones/api/v1/beneficiarias/46",
                    respuesta(200, ENTIDAD_46)));

    List<DonacionPlanificable> planificables =
        remotas(falso.client())
            .ubicar(
                List.of(
                    new DonacionAsignada(DONACION_1, 45L),
                    new DonacionAsignada(DONACION_2, 46L),
                    new DonacionAsignada(DONACION_3, 47L)));

    assertEquals(
        List.of(
            new DonacionPlanificable(
                DONACION_2, 46L, "Calle Falsa 123", new Coordenadas(-34.6, -58.4))),
        planificables);
  }

  @Test
  void ubicarConErrorHttpDeLaEntidadConservaLaCausaYNombraLaEntidad() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/beneficiarias/45",
                respuesta(500, "{\"detail\":\"falla interna\"}")));

    RuntimeException ex =
        assertThrows(
            RuntimeException.class,
            () -> remotas(falso.client()).ubicar(List.of(new DonacionAsignada(DONACION_1, 45L))));

    assertTrue(ex.getMessage().contains("45"), ex.getMessage());
    assertNotNull(ex.getCause(), "debe conservar la causa");
    assertTrue(ex.getCause().getMessage().contains("Error HTTP 500"), ex.getCause().getMessage());
    assertTrue(ex.getCause().getMessage().contains("falla interna"), ex.getCause().getMessage());
  }

  @Test
  void ubicarConJsonInvalidoDeLaEntidadConservaLaCausa() throws Exception {
    ClienteFalso falso =
        clienteQueResponde(
            Map.of(
                "http://donaciones/api/v1/beneficiarias/45", respuesta(200, "no-json")));

    RuntimeException ex =
        assertThrows(
            RuntimeException.class,
            () -> remotas(falso.client()).ubicar(List.of(new DonacionAsignada(DONACION_1, 45L))));

    assertTrue(ex.getMessage().contains("45"), ex.getMessage());
    assertInstanceOf(JsonProcessingException.class, ex.getCause());
  }

  @Test
  void ubicarSinDonacionesNoHaceConsultas() throws Exception {
    ClienteFalso falso = clienteQueResponde(new HashMap<>());

    assertEquals(List.of(), remotas(falso.client()).ubicar(List.of()));
    verify(falso.client(), times(0)).send(any(), any());
  }

  private String body(HttpRequest request) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    request
        .bodyPublisher()
        .orElseThrow()
        .subscribe(
            new Flow.Subscriber<>() {
              @Override
              public void onSubscribe(Flow.Subscription subscription) {
                subscription.request(Long.MAX_VALUE);
              }

              @Override
              public void onNext(ByteBuffer item) {
                byte[] chunk = new byte[item.remaining()];
                item.get(chunk);
                bytes.writeBytes(chunk);
              }

              @Override
              public void onError(Throwable throwable) {
                throw new AssertionError(throwable);
              }

              @Override
              public void onComplete() {}
            });
    return bytes.toString(StandardCharsets.UTF_8);
  }
}
