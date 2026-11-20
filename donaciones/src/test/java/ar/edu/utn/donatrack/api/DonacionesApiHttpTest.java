package ar.edu.utn.donatrack.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.EstadoDonacion;
import ar.edu.utn.donatrack.domain.notificaciones.NotificadorPorCanal;
import ar.edu.utn.donatrack.domain.notificaciones.ResultadoEnvio;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.BaseDePrueba;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.Javalin;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DonacionesApiHttpTest implements WithSimplePersistenceUnit {
  private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
  private final HttpClient client = HttpClient.newHttpClient();
  private Javalin app;
  private String baseUrl;
  private String sessionCookie;
  private List<String> mensajesEnviados;

  @BeforeEach
  void start() throws Exception {
    Clock clock = Clock.fixed(Instant.parse("2026-09-11T12:00:00Z"), ZoneOffset.UTC);
    mensajesEnviados = new CopyOnWriteArrayList<>();
    NotificadorPorCanal notificador =
        new NotificadorPorCanal(
            (destinatario, asunto, mensaje) -> {
              mensajesEnviados.add(mensaje);
              return ResultadoEnvio.aceptado();
            },
            (destinatario, mensaje) -> {
              mensajesEnviados.add(mensaje);
              return ResultadoEnvio.aceptado();
            },
            (destinatario, mensaje) -> {
              mensajesEnviados.add(mensaje);
              return ResultadoEnvio.aceptado();
            });
    ServicioNotificaciones notificaciones = new ServicioNotificaciones(notificador);
    app = ApiDePrueba.crear(clock, notificaciones).start(0);
    baseUrl = "http://localhost:" + app.port();
    sessionCookie = iniciarSesionComoAdmin();
  }

  private String iniciarSesionComoAdmin() throws IOException, InterruptedException {
    HttpRequest loginRequest =
        HttpRequest.newBuilder(URI.create(baseUrl + "/login"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    "email=admin%40donatrack.local&password=admin123"))
            .build();
    HttpResponse<String> loginResponse =
        client.send(loginRequest, HttpResponse.BodyHandlers.ofString());
    return loginResponse.headers().firstValue("Set-Cookie").orElse("");
  }

  @Test
  void cargaCompletaSegmentaPorSubcategoriaVencimientoYEstado() throws Exception {
    UUID donanteId = crearDonante();
    String bienes =
        "["
            + bienCarga("Silla nueva", "Sillas", "MOBILIARIO", "NUEVO", null)
            + ","
            + bienCarga("Silla usada", "Sillas", "MOBILIARIO", "USADO", null)
            + ","
            + bienCarga("Fideos cortos", "Fideos", "ALIMENTO", "NO_APLICA", "2027-01-01")
            + ","
            + bienCarga("Fideos largos", "Fideos", "ALIMENTO", "NO_APLICA", "2027-01-01")
            + ","
            + bienCarga("Otro lote", "Fideos", "ALIMENTO", "NO_APLICA", "2027-02-01")
            + "]";
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/donaciones",
            "{\"donanteId\":\"" + donanteId + "\",\"bienes\":" + bienes + "}");
    assertEquals(201, response.statusCode(), response.body());
    JsonNode creadas = json(response);
    assertEquals(4, creadas.size());
    java.util.Set<String> ids = new java.util.HashSet<>();
    int total = 0;
    for (JsonNode donacion : creadas) {
      ids.add(donacion.get("id").asText());
      JsonNode primero = donacion.get("bienes").get(0);
      for (JsonNode bien : donacion.get("bienes")) {
        assertEquals(primero.get("subcategoria"), bien.get("subcategoria"));
        assertEquals(primero.get("fechaVencimiento"), bien.get("fechaVencimiento"));
        assertEquals(primero.get("estadoDeUso"), bien.get("estadoDeUso"));
        total++;
      }
    }
    assertEquals(4, ids.size());
    assertEquals(5, total);
  }

  @Test
  void estadoEsObligatorioParaMobiliarioYVestimentaYLaCargaEsAtomica() throws Exception {
    UUID donanteId = crearDonante();
    for (String categoria : List.of("MOBILIARIO", "VESTIMENTA")) {
      for (String estado : java.util.Arrays.asList(null, "NO_APLICA")) {
        String bienes =
            "["
                + bienCarga("Arroz", "Arroz", "ALIMENTO", "NO_APLICA", null)
                + ","
                + bienCarga("Sin estado", "Prueba" + categoria, categoria, estado, null)
                + "]";
        HttpResponse<String> response =
            request(
                "POST",
                "/api/v1/donaciones",
                "{\"donanteId\":\"" + donanteId + "\",\"bienes\":" + bienes + "}");
        assertEquals(400, response.statusCode(), response.body());
        assertEquals(0, json(request("GET", "/api/v1/donaciones", null)).size());
      }
    }
  }

  @Test
  void editarRechazaMezclarSegmentosSinModificarLaDonacion() throws Exception {
    UUID donanteId = crearDonante();
    UUID id = crearDonacion(donanteId, "Arroz");
    String original = request("GET", "/api/v1/donaciones/" + id, null).body();
    String primero = bienCarga("Arroz", "Arroz", "ALIMENTO", "NO_APLICA", null);
    for (String otro :
        List.of(
            bienCarga("Fideos", "Fideos", "ALIMENTO", "NO_APLICA", null),
            bienCarga("Arroz", "Arroz", "ALIMENTO", "NO_APLICA", "2027-01-01"),
            bienCarga("Arroz", "Arroz", "ALIMENTO", "NUEVO", null))) {
      HttpResponse<String> response =
          request("PUT", "/api/v1/donaciones/" + id, "{\"bienes\":[" + primero + "," + otro + "]}");
      assertEquals(400, response.statusCode(), response.body());
      assertEquals(
          mapper.readTree(original), json(request("GET", "/api/v1/donaciones/" + id, null)));
    }
  }

  private String bienCarga(
      String descripcion, String subcategoria, String categoria, String estado, String vencimiento)
      throws Exception {
    var bien = mapper.createObjectNode();
    bien.put("descripcion", descripcion);
    bien.put("cantidad", 1);
    bien.put("unidad", "UNIDADES");
    bien.put("subcategoria", subcategoria);
    bien.put("categoria", categoria);
    if (estado != null) bien.put("estadoDeUso", estado);
    if (vencimiento != null) bien.put("fechaVencimiento", vencimiento);
    return mapper.writeValueAsString(bien);
  }

  @Test
  void altaDeDonanteEnviaUnaBienvenidaUnaSolaVez() throws Exception {
    UUID donanteId = crearDonante();

    long bienvenidas = mensajesEnviados.stream().filter(m -> m.contains("DonaTrack")).count();

    assertEquals(1, bienvenidas);
    assertEquals(200, request("GET", "/api/v1/donantes/" + donanteId, null).statusCode());
    assertEquals(1, mensajesEnviados.size());
  }

  @Test
  void falloDeBienvenidaNoRevierteElAlta() throws Exception {
    app.stop();
    AtomicInteger intentos = new AtomicInteger();
    NotificadorPorCanal notificador =
        new NotificadorPorCanal(
            (destinatario, asunto, mensaje) -> {
              intentos.incrementAndGet();
              return ResultadoEnvio.fallido("proveedor caído");
            },
            (destinatario, mensaje) -> {
              intentos.incrementAndGet();
              return ResultadoEnvio.fallido("proveedor caído");
            },
            (destinatario, mensaje) -> {
              intentos.incrementAndGet();
              return ResultadoEnvio.fallido("proveedor caído");
            });
    ServicioNotificaciones notificaciones = new ServicioNotificaciones(notificador);
    Clock clock = Clock.fixed(Instant.parse("2026-09-11T12:00:00Z"), ZoneOffset.UTC);
    app = ApiDePrueba.crear(clock, notificaciones).start(0);
    baseUrl = "http://localhost:" + app.port();
    // Las sesiones viven en memoria: la app nueva no conoce la cookie de la anterior.
    sessionCookie = iniciarSesionComoAdmin();

    HttpResponse<String> response =
        request("POST", "/api/v1/donantes", donanteJson("Sofía", "Pérez", "sofia@example.org"));

    assertEquals(201, response.statusCode(), response.body());
    assertEquals(1, intentos.get());
  }

  @AfterEach
  void stop() {
    app.stop();
  }

  @AfterEach
  void limpiarPersistencia() {
    BaseDePrueba.vaciar();
  }

  @Test
  void crudsCompletosRespetanCodigosHttpYErrores() throws Exception {
    UUID donanteId = crearDonante();
    assertEquals(200, request("GET", "/api/v1/donantes", null).statusCode());
    assertEquals(404, request("GET", "/donantes", null).statusCode());
    assertEquals(200, request("GET", "/api/v1/donantes/" + donanteId, null).statusCode());

    HttpResponse<String> donanteActualizado =
        request(
            "PUT",
            "/api/v1/donantes/" + donanteId,
            donanteJson("Ana", "Gómez", "ana.gomez@example.org"));
    assertEquals(200, donanteActualizado.statusCode());
    assertEquals("Ana", json(donanteActualizado).get("nombre").asText());

    long entidadId = crearEntidad("Comedor Central");
    assertEquals(200, request("GET", "/api/v1/beneficiarias", null).statusCode());
    HttpResponse<String> entidadActualizada =
        request(
            "PUT",
            "/api/v1/beneficiarias/" + entidadId,
            """
            {"razonSocial":"Comedor Central","direccion":"Nueva 456","telefono":"1122223333","correos":["contacto@comedor.org"]}
            """);
    assertEquals(200, entidadActualizada.statusCode());

    UUID necesidadId = crearNecesidad(entidadId, "Fideos");
    assertEquals(
        200,
        request("GET", "/api/v1/beneficiarias/" + entidadId + "/necesidades", null).statusCode());
    HttpResponse<String> necesidadActualizada =
        request(
            "PUT",
            "/api/v1/beneficiarias/" + entidadId + "/necesidades/" + necesidadId,
            necesidadJson("Fideos", 20));
    assertEquals(200, necesidadActualizada.statusCode());
    assertEquals(20, json(necesidadActualizada).get("cantidadObjetivo").asInt());

    UUID donacionId = crearDonacion(donanteId, "Fideos");
    assertEquals(200, request("GET", "/api/v1/donaciones", null).statusCode());
    HttpResponse<String> donacionActualizada =
        request(
            "PUT",
            "/api/v1/donaciones/" + donacionId,
            """
            {"bienes":[{"descripcion":"Fideos largos","cantidad":12,"unidad":"KILOGRAMOS","estadoDeUso":"NO_APLICA","subcategoria":"Fideos","categoria":"ALIMENTO"}]}
            """);
    assertEquals(200, donacionActualizada.statusCode());

    assertEquals(204, request("DELETE", "/api/v1/donaciones/" + donacionId, null).statusCode());
    assertEquals(
        204,
        request(
                "DELETE",
                "/api/v1/beneficiarias/" + entidadId + "/necesidades/" + necesidadId,
                null)
            .statusCode());
    assertEquals(204, request("DELETE", "/api/v1/beneficiarias/" + entidadId, null).statusCode());
    assertEquals(204, request("DELETE", "/api/v1/donantes/" + donanteId, null).statusCode());

    HttpResponse<String> inexistente =
        request("GET", "/api/v1/donaciones/" + UUID.randomUUID(), null);
    assertEquals(404, inexistente.statusCode());
    assertEquals("NOT_FOUND", json(inexistente).get("code").asText());

    HttpResponse<String> invalido = request("POST", "/api/v1/donantes", "{}");
    assertEquals(400, invalido.statusCode());
    assertEquals("VALIDATION_ERROR", json(invalido).get("code").asText());
    assertFalse(json(invalido).get("details").isEmpty());
  }

  @Test
  void necesidadesSoloSeResuelvenDentroDeSuEntidad() throws Exception {
    long entidadId = crearEntidad("Comedor Propietario");
    long otraEntidadId = crearEntidad("Comedor Ajeno");
    UUID necesidadId = crearNecesidad(entidadId, "Harina");

    String rutaAjena = "/api/v1/beneficiarias/" + otraEntidadId + "/necesidades/" + necesidadId;
    assertEquals(404, request("GET", rutaAjena, null).statusCode());
    assertEquals(404, request("PUT", rutaAjena, necesidadJson("Harina", 20)).statusCode());
    assertEquals(404, request("DELETE", rutaAjena, null).statusCode());
    assertEquals(
        404,
        request("GET", "/api/v1/beneficiarias/" + Long.MAX_VALUE + "/necesidades", null)
            .statusCode());
    assertEquals(
        404,
        request(
                "POST",
                "/api/v1/beneficiarias/" + Long.MAX_VALUE + "/necesidades",
                necesidadJson("Harina", 10))
            .statusCode());
    assertEquals(404, request("GET", "/api/v1/necesidades/" + necesidadId, null).statusCode());

    assertEquals(
        200,
        request("GET", "/api/v1/beneficiarias/" + entidadId + "/necesidades/" + necesidadId, null)
            .statusCode());
  }

  @Test
  void transicionesDeEntregaYFotosQuedanAuditadas() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Auditada");
    crearNecesidad(entidadId, "Leche");
    UUID donacionId = crearDonacion(donanteId, "Leche");

    asignarDesdePropuesta(donacionId, entidadId);
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"LISTA_PARA_ENTREGAR\"}")
            .statusCode());
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"EN_TRASLADO\",\"idCamion\":\"AA123BB\"}")
            .statusCode());

    HttpResponse<String> noRecibida =
        request(
            "PATCH",
            "/api/v1/donaciones/" + donacionId + "/estado",
            "{\"estado\":\"ENTREGA_FALLIDA\",\"justificacion\":\"No había responsables\"}");
    assertEquals(200, noRecibida.statusCode());
    assertEquals("ENTREGA_FALLIDA", json(noRecibida).get("estado").asText());

    HttpResponse<String> historial =
        request("GET", "/api/v1/donaciones/" + donacionId + "/historial-estados", null);
    assertEquals(200, historial.statusCode());
    JsonNode eventos = json(historial);
    assertEquals(4, eventos.size());
    assertEquals("ENTREGA_FALLIDA", eventos.get(3).get("estadoAlcanzado").asText());
    assertEquals("No había responsables", eventos.get(3).get("justificacion").asText());

    HttpResponse<String> foto =
        request(
            "POST",
            "/api/v1/donaciones/" + donacionId + "/fotos",
            "{\"url\":\"https://cdn.example.org/evidencia.jpg\"}");
    assertEquals(201, foto.statusCode());
    assertEquals("https://cdn.example.org/evidencia.jpg", json(foto).get("url").asText());

    UUID donacionRecibidaId = crearDonacion(donanteId, "Leche");
    llevarATraslado(donacionRecibidaId, entidadId);
    HttpResponse<String> recibida =
        request(
            "PATCH",
            "/api/v1/donaciones/" + donacionRecibidaId + "/estado",
            "{\"estado\":\"ENTREGADA\"}");
    assertEquals(200, recibida.statusCode());
    assertEquals("ENTREGADA", json(recibida).get("estado").asText());
  }

  @Test
  void matchmakingSeEjecutaConsultaYSeleccionaADemanda() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Comedor Match");
    crearNecesidad(entidadId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");
    UUID idOtraDonacion = crearDonacion(donanteId, "Arroz");

    HttpResponse<String> ejecucion =
        request("POST", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null);
    assertEquals(201, ejecucion.statusCode());
    assertEquals(donacionId.toString(), json(ejecucion).get("donacionId").asText());
    assertFalse(json(ejecucion).get("candidatos").isEmpty());
    assertEquals(
        201,
        request("POST", "/api/v1/donaciones/" + idOtraDonacion + "/propuesta-asignacion", null)
            .statusCode());

    HttpResponse<String> propuestas = request("GET", "/api/v1/propuestas-asignacion", null);
    assertEquals(200, propuestas.statusCode());
    assertEquals(2, json(propuestas).size());
    assertTrue(propuestas.body().contains(donacionId.toString()));
    assertTrue(propuestas.body().contains(idOtraDonacion.toString()));

    HttpResponse<String> ranking =
        request("GET", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null);
    assertEquals(200, ranking.statusCode());
    assertTrue(ranking.body().contains(Long.toString(entidadId)));

    HttpResponse<String> seleccion =
        request(
            "PUT",
            "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
            "{\"entidadBeneficiariaId\":" + entidadId + "}");
    assertEquals(200, seleccion.statusCode());
    assertEquals("ASIGNACION_REALIZADA", json(seleccion).get("estado").asText());
    assertEquals(entidadId, json(seleccion).get("entidadBeneficiariaId").asLong());
    long asignacionesAntesDeRepetir =
        mensajesEnviados.stream().filter(m -> m.contains("asignad")).count();
    assertEquals(
        200,
        request(
                "PUT",
                "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
                "{\"entidadBeneficiariaId\":" + entidadId + "}")
            .statusCode());
    assertEquals(
        asignacionesAntesDeRepetir,
        mensajesEnviados.stream().filter(m -> m.contains("asignad")).count());
    HttpResponse<String> pendientes = request("GET", "/api/v1/propuestas-asignacion", null);
    assertEquals(200, pendientes.statusCode());
    assertEquals(1, json(pendientes).size());
    assertEquals(idOtraDonacion.toString(), json(pendientes).get(0).get("donacionId").asText());
    assertEquals(
        201,
        request("POST", "/api/v1/donaciones/" + idOtraDonacion + "/propuesta-asignacion", null)
            .statusCode());
    assertEquals(204, request("DELETE", "/api/v1/donaciones/" + idOtraDonacion, null).statusCode());
    assertEquals(0, json(request("GET", "/api/v1/propuestas-asignacion", null)).size());
    assertEquals(
        404, request("PUT", "/api/v1/donaciones/" + donacionId + "/asignacion", null).statusCode());
    assertEquals(404, request("POST", "/api/v1/propuestas-asignacion", null).statusCode());
    assertEquals(404, request("PUT", "/api/v1/propuestas-asignacion", null).statusCode());
    assertEquals(404, request("DELETE", "/api/v1/propuestas-asignacion", null).statusCode());
  }

  @Test
  void seleccionDeOtraEntidadSobreDonacionAsignadaDevuelveConflictYNoReasigna() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Comedor Asignado");
    long otraEntidadId = crearEntidad("Comedor Otro");
    crearNecesidad(entidadId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");
    assertEquals(
        201,
        request("POST", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null)
            .statusCode());
    assertEquals(
        200,
        request(
                "PUT",
                "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
                "{\"entidadBeneficiariaId\":" + entidadId + "}")
            .statusCode());

    HttpResponse<String> reasignacion =
        request(
            "PUT",
            "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
            "{\"entidadBeneficiariaId\":" + otraEntidadId + "}");

    assertEquals(409, reasignacion.statusCode());
    assertEquals(
        "La donación ya tiene una entidad beneficiaria asignada.",
        json(reasignacion).get("message").asText());
    HttpResponse<String> donacion = request("GET", "/api/v1/donaciones/" + donacionId, null);
    assertEquals(entidadId, json(donacion).get("entidadBeneficiariaId").asLong());
  }

  @Test
  void donanteConDonacionesNoSePuedeEliminar() throws Exception {
    UUID donanteId = crearDonante();
    UUID donacionId = crearDonacion(donanteId, "Arroz");

    HttpResponse<String> borrado = request("DELETE", "/api/v1/donantes/" + donanteId, null);

    assertEquals(409, borrado.statusCode());
    assertEquals(
        "No se puede eliminar un donante con donaciones asociadas.",
        json(borrado).get("message").asText());
    assertEquals(200, request("GET", "/api/v1/donantes/" + donanteId, null).statusCode());

    assertEquals(204, request("DELETE", "/api/v1/donaciones/" + donacionId, null).statusCode());
    assertEquals(204, request("DELETE", "/api/v1/donantes/" + donanteId, null).statusCode());
  }

  @Test
  void entidadConDonacionAsignadaNoSePuedeEliminar() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Comedor Con Donaciones");
    crearNecesidad(entidadId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");
    request("POST", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null);
    assertEquals(
        200,
        request(
                "PUT",
                "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
                "{\"entidadBeneficiariaId\":" + entidadId + "}")
            .statusCode());

    HttpResponse<String> borrado = request("DELETE", "/api/v1/beneficiarias/" + entidadId, null);

    assertEquals(409, borrado.statusCode());
    assertEquals(
        "No se puede eliminar una entidad con donaciones asignadas.",
        json(borrado).get("message").asText());
    assertEquals(
        200,
        request("GET", "/api/v1/beneficiarias/" + entidadId + "/necesidades", null).statusCode());
  }

  @Test
  void seleccionDeEntidadFueraDelRankingDevuelveConflict() throws Exception {
    UUID donanteId = crearDonante();
    long entidadRankeadaId = crearEntidad("Comedor Match");
    long entidadNoRankeadaId = crearEntidad("Comedor Sin Match");
    crearNecesidad(entidadRankeadaId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");

    assertEquals(
        201,
        request("POST", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null)
            .statusCode());

    HttpResponse<String> seleccion =
        request(
            "PUT",
            "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
            "{\"entidadBeneficiariaId\":" + entidadNoRankeadaId + "}");

    assertEquals(409, seleccion.statusCode());
    assertEquals("CONFLICT", json(seleccion).get("code").asText());
    assertEquals(
        "La entidad no pertenece al ranking vigente.", json(seleccion).get("message").asText());
  }

  @Test
  void patchNoPermiteBypassearLaAsignacionAdministrativa() throws Exception {
    UUID donanteId = crearDonante();
    long entidadRankeadaId = crearEntidad("Comedor Match");
    crearNecesidad(entidadRankeadaId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");

    HttpResponse<String> respuesta =
        request(
            "PATCH",
            "/api/v1/donaciones/" + donacionId + "/estado",
            "{\"estado\":\"ASIGNACION_REALIZADA\"}");

    assertEquals(400, respuesta.statusCode());
    assertEquals("VALIDATION_ERROR", json(respuesta).get("code").asText());
    assertEquals(
        "EN_DEPOSITO",
        json(request("GET", "/api/v1/donaciones/" + donacionId, null)).get("estado").asText());
  }

  // Regresión: el cambio de estado lo comparten la API y la vista de la administración.
  @Test
  void patchConUnaTransicionQueElDominioRechazaRespondeConflictoSinCambiarElEstado()
      throws Exception {
    UUID donacionId = crearDonacion(crearDonante(), "Arroz");

    HttpResponse<String> respuesta =
        request(
            "PATCH", "/api/v1/donaciones/" + donacionId + "/estado", "{\"estado\":\"ENTREGADA\"}");

    assertEquals(409, respuesta.statusCode(), respuesta.body());
    assertEquals("INVALID_STATE", json(respuesta).get("code").asText());
    assertEquals(
        "No se puede confirmar la entrega en estado EN_DEPOSITO",
        json(respuesta).get("message").asText());
    assertEquals(
        "EN_DEPOSITO",
        json(request("GET", "/api/v1/donaciones/" + donacionId, null)).get("estado").asText());
  }

  @Test
  void transicionMasivaAAsignacionRealizadaRespondeEstadoNoPermitido() throws Exception {
    UUID donacionId = crearDonacion(crearDonante(), "Arroz");

    HttpResponse<String> respuesta =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\"" + donacionId + "\",\"estado\":\"ASIGNACION_REALIZADA\"}]");

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertEquals("BAD_REQUEST", json(respuesta).get("code").asText());
    assertEquals("Estado no permitido.", json(respuesta).get("message").asText());
    assertEquals(
        "EN_DEPOSITO",
        json(request("GET", "/api/v1/donaciones/" + donacionId, null)).get("estado").asText());
  }

  @Test
  void transicionMasivaConEstadoCambiaElEstado() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Masivo Estado");
    crearNecesidad(entidadId, "Lentejas");
    UUID donacionId = crearDonacion(donanteId, "Lentejas");
    asignarDesdePropuesta(donacionId, entidadId);

    HttpResponse<String> respuesta =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\"" + donacionId + "\",\"estado\":\"LISTA_PARA_ENTREGAR\"}]");

    assertEquals(200, respuesta.statusCode(), respuesta.body());
    assertEquals(
        "LISTA_PARA_ENTREGAR",
        json(request("GET", "/api/v1/donaciones/" + donacionId, null)).get("estado").asText());
  }

  @Test
  void transicionMasivaConNuevoEstadoRespondeBadRequestYNoCambiaElEstado() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Masivo Viejo");
    crearNecesidad(entidadId, "Garbanzos");
    UUID donacionId = crearDonacion(donanteId, "Garbanzos");
    asignarDesdePropuesta(donacionId, entidadId);

    HttpResponse<String> respuesta =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\""
                + donacionId
                + "\",\"nuevoEstado\":\"LISTA_PARA_ENTREGAR\"}]");

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertEquals("MALFORMED_REQUEST", json(respuesta).get("code").asText(), respuesta.body());
    assertEquals(
        "ASIGNACION_REALIZADA",
        json(request("GET", "/api/v1/donaciones/" + donacionId, null)).get("estado").asText());
  }

  @Test
  void transicionMasivaConJsonMalFormadoRespondeBadRequest() throws Exception {
    HttpResponse<String> respuesta = request("PATCH", "/api/v1/donaciones/estado", "[{");

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertEquals("MALFORMED_REQUEST", json(respuesta).get("code").asText(), respuesta.body());
  }

  @Test
  void transicionMasivaConUnCampoDeOtroTipoRespondeBadRequest() throws Exception {
    HttpResponse<String> respuesta =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\"no-es-un-uuid\",\"estado\":\"ENTREGADA\"}]");

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertEquals("MALFORMED_REQUEST", json(respuesta).get("code").asText(), respuesta.body());
    assertEquals(
        "El cuerpo o los parámetros son inválidos.",
        json(respuesta).get("message").asText(),
        respuesta.body());
  }

  @Test
  void cargaUnaDonacionLaSegmentaYDevuelveLasDonacionesCreadas() throws Exception {
    UUID donanteId = crearDonante();

    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/donaciones",
            """
            {"donanteId":"%s","bienes":[
              {"descripcion":"Silla nueva","cantidad":2,"unidad":"UNIDADES","estadoDeUso":"NUEVO","subcategoria":"Sillas","categoria":"MOBILIARIO"},
              {"descripcion":"Silla usada","cantidad":3,"unidad":"UNIDADES","estadoDeUso":"USADO","subcategoria":"Sillas","categoria":"MOBILIARIO"},
              {"descripcion":"Mesa nueva","cantidad":1,"unidad":"UNIDADES","estadoDeUso":"NUEVO","subcategoria":"Mesas","categoria":"MOBILIARIO"}
            ]}
            """
                .formatted(donanteId));

    assertEquals(201, response.statusCode(), response.body());
    JsonNode donaciones = json(response);
    assertEquals(3, donaciones.size());
    for (JsonNode donacion : donaciones) {
      assertEquals(donanteId.toString(), donacion.get("donanteId").asText());
      assertEquals(1, donacion.get("bienes").size());
    }
  }

  @Test
  void elCatalogoDeSubcategoriasSeListaYDaDeAltaUnaEntrada() throws Exception {
    String nombre = "Catalogo-" + UUID.randomUUID();

    HttpResponse<String> creada =
        request(
            "POST",
            "/api/v1/subcategorias",
            "{\"nombre\":\"" + nombre + "\",\"categoria\":\"ALIMENTO\"}");
    assertEquals(201, creada.statusCode(), creada.body());
    assertEquals(nombre, json(creada).get("nombre").asText());
    assertEquals("ALIMENTO", json(creada).get("categoria").asText());

    HttpResponse<String> duplicada =
        request(
            "POST",
            "/api/v1/subcategorias",
            "{\"nombre\":\"" + nombre + "\",\"categoria\":\"MOBILIARIO\"}");
    assertEquals(409, duplicada.statusCode(), duplicada.body());
    assertEquals("CONFLICT", json(duplicada).get("code").asText());

    HttpResponse<String> listado = request("GET", "/api/v1/subcategorias", null);
    assertEquals(200, listado.statusCode());
    long coincidencias = 0;
    for (JsonNode entrada : json(listado)) {
      if (nombre.equals(entrada.get("nombre").asText())) {
        coincidencias++;
        assertEquals("ALIMENTO", entrada.get("categoria").asText());
      }
    }
    assertEquals(1, coincidencias, "La entrada creada debe aparecer una sola vez en el listado");
  }

  @Test
  void unaNecesidadNuevaResuelveSuSubcategoriaEnElCatalogoYLaReutilizaSinDuplicar()
      throws Exception {
    long entidadId = crearEntidad("Comedor Catálogo");
    String nombre = "Necesidad-" + UUID.randomUUID();

    HttpResponse<String> primera =
        request(
            "POST",
            "/api/v1/beneficiarias/" + entidadId + "/necesidades",
            necesidadJson(nombre, 10));
    assertEquals(201, primera.statusCode(), primera.body());
    assertEquals(
        1,
        subcategoriasConNombre(nombre).size(),
        "La necesidad con un nombre nuevo debe insertar una sola fila de catálogo");

    HttpResponse<String> segunda =
        request(
            "POST",
            "/api/v1/beneficiarias/" + entidadId + "/necesidades",
            necesidadJson(nombre, 20));
    assertEquals(201, segunda.statusCode(), segunda.body());
    assertEquals(
        1,
        subcategoriasConNombre(nombre).size(),
        "La segunda necesidad debe reutilizar la fila del catálogo en lugar de insertar otra");
  }

  @Test
  void elAltaDeSubcategoriasRechazaUnNombreEnBlanco() throws Exception {
    HttpResponse<String> respuesta =
        request("POST", "/api/v1/subcategorias", "{\"nombre\":\"   \",\"categoria\":\"ALIMENTO\"}");

    assertEquals(400, respuesta.statusCode(), respuesta.body());
    assertEquals("VALIDATION_ERROR", json(respuesta).get("code").asText());
    assertFalse(json(respuesta).get("details").isEmpty());
  }

  @Test
  void elAltaDuplicadaDelCatalogoRespondeConflictoYSinModificarLaEntradaExistente()
      throws Exception {
    String nombre = "Catalogo-" + UUID.randomUUID();
    HttpResponse<String> creada =
        request(
            "POST",
            "/api/v1/subcategorias",
            "{\"nombre\":\"" + nombre + "\",\"categoria\":\"ALIMENTO\"}");
    assertEquals(201, creada.statusCode(), creada.body());

    HttpResponse<String> duplicada =
        request(
            "POST",
            "/api/v1/subcategorias",
            "{\"nombre\":\"" + nombre + "\",\"categoria\":\"MOBILIARIO\"}");

    assertEquals(409, duplicada.statusCode(), duplicada.body());
    assertEquals("CONFLICT", json(duplicada).get("code").asText());
    assertEquals(
        "Ya existe una subcategoría con ese nombre.", json(duplicada).get("message").asText());
    assertTrue(json(duplicada).get("details").isEmpty());
    List<SubCategoria> entradas = subcategoriasConNombre(nombre);
    assertEquals(1, entradas.size(), "El rechazo no debe insertar una segunda fila");
    assertEquals(
        Categoria.ALIMENTO,
        entradas.get(0).getCategoria(),
        "El rechazo no debe modificar la categoría de la entrada existente");
  }

  private UUID crearDonante() throws Exception {
    HttpResponse<String> response =
        request("POST", "/api/v1/donantes", donanteJson("Sofía", "Pérez", "sofia@example.org"));
    assertEquals(201, response.statusCode(), response.body());
    return UUID.fromString(json(response).get("id").asText());
  }

  private long crearEntidad(String razonSocial) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/beneficiarias",
            "{\"razonSocial\":\""
                + razonSocial
                + "\",\"direccion\":\"Calle 123\",\"telefono\":\"1111111111\",\"correos\":[\"entidad@example.org\"]}");
    assertEquals(201, response.statusCode(), response.body());
    return Long.parseLong(json(response).get("id").asText());
  }

  private UUID crearNecesidad(long entidadId, String subcategoria) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/beneficiarias/" + entidadId + "/necesidades",
            necesidadJson(subcategoria, 10));
    assertEquals(201, response.statusCode(), response.body());
    return UUID.fromString(json(response).get("id").asText());
  }

  private UUID crearDonacion(UUID donanteId, String subcategoria) throws Exception {
    HttpResponse<String> response =
        request(
            "POST",
            "/api/v1/donaciones",
            "{\"donanteId\":\""
                + donanteId
                + "\",\"bienes\":[{\"descripcion\":\"Producto\",\"cantidad\":10,\"unidad\":\"KILOGRAMOS\",\"estadoDeUso\":\"NO_APLICA\",\"subcategoria\":\""
                + subcategoria
                + "\",\"categoria\":\"ALIMENTO\"}]}");
    assertEquals(201, response.statusCode(), response.body());
    return UUID.fromString(json(response).get(0).get("id").asText());
  }

  private List<SubCategoria> subcategoriasConNombre(String nombre) {
    return createQuery("select s from SubCategoria s where s.nombre = :nombre", SubCategoria.class)
        .setParameter("nombre", nombre)
        .getResultList();
  }

  private void llevarATraslado(UUID donacionId, long entidadId) throws Exception {
    asignarDesdePropuesta(donacionId, entidadId);
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"LISTA_PARA_ENTREGAR\"}")
            .statusCode());
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"EN_TRASLADO\",\"idCamion\":\"AA123BB\"}")
            .statusCode());
  }

  @Test
  void transicionMasivaIniciaTrasladoConCamionYUrlUnaVez() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Ruta");
    crearNecesidad(entidadId, "Arroz");
    UUID donacionId = crearDonacion(donanteId, "Arroz");
    asignarDesdePropuesta(donacionId, entidadId);
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"LISTA_PARA_ENTREGAR\"}")
            .statusCode());

    int antes = mensajesEnviados.size();
    HttpResponse<String> response =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\""
                + donacionId
                + "\",\"estado\":\"EN_TRASLADO\",\"idCamion\":\"AB123CD\"}]");

    assertEquals(200, response.statusCode(), response.body());
    Donacion donacion =
        createQuery("select d from Donacion d where d.id = :id", Donacion.class)
            .setParameter("id", donacionId)
            .getSingleResult();
    assertEquals("AB123CD", donacion.getIdCamion().orElseThrow());
    var nuevas = mensajesEnviados.subList(antes, antes + 2);
    assertEquals(2, nuevas.size());
    for (String mensaje : nuevas) {
      assertEquals(1, apariciones(mensaje, "https://mapa.donatrack.org/tracking/AB123CD"));
    }
  }

  @Test
  void transicionMasivaRevertidaNoEnviaAvisos() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Lote");
    crearNecesidad(entidadId, "Fideos");
    UUID enTraslado = crearDonacion(donanteId, "Fideos");
    llevarATraslado(enTraslado, entidadId);
    UUID enDeposito = crearDonacion(donanteId, "Fideos");

    int antes = mensajesEnviados.size();
    HttpResponse<String> response =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\""
                + enTraslado
                + "\",\"estado\":\"ENTREGADA\"},"
                + "{\"idDonacion\":\""
                + enDeposito
                + "\",\"estado\":\"ENTREGADA\"}]");

    assertEquals(409, response.statusCode(), response.body());
    assertEquals(List.of(), mensajesEnviados.subList(antes, mensajesEnviados.size()));
  }

  @Test
  void transicionMasivaConCamionInvalidoNoPersisteNingunItem() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Lote Camion");
    crearNecesidad(entidadId, "Harina");
    UUID valida = crearDonacion(donanteId, "Harina");
    UUID sinCamion = crearDonacion(donanteId, "Harina");
    for (UUID donacionId : List.of(valida, sinCamion)) {
      asignarDesdePropuesta(donacionId, entidadId);
      assertEquals(
          200,
          request(
                  "PATCH",
                  "/api/v1/donaciones/" + donacionId + "/estado",
                  "{\"estado\":\"LISTA_PARA_ENTREGAR\"}")
              .statusCode());
    }

    int antes = mensajesEnviados.size();
    HttpResponse<String> response =
        request(
            "PATCH",
            "/api/v1/donaciones/estado",
            "[{\"idDonacion\":\""
                + valida
                + "\",\"estado\":\"EN_TRASLADO\",\"idCamion\":\"AD789EF\"},"
                + "{\"idDonacion\":\""
                + sinCamion
                + "\",\"estado\":\"EN_TRASLADO\",\"idCamion\":\" \"}]");

    assertEquals(400, response.statusCode(), response.body());
    assertEquals("INVALID_ARGUMENT", json(response).get("code").asText(), response.body());
    for (UUID donacionId : List.of(valida, sinCamion)) {
      Donacion donacion =
          createQuery("select d from Donacion d where d.id = :id", Donacion.class)
              .setParameter("id", donacionId)
              .getSingleResult();
      assertEquals(EstadoDonacion.LISTA_PARA_ENTREGAR, donacion.getEstado());
      assertTrue(donacion.getIdCamion().isEmpty());
    }
    assertEquals(List.of(), mensajesEnviados.subList(antes, mensajesEnviados.size()));
  }

  @Test
  void transicionIndividualExigeCamionYRegistraPatenteConUrlUnaVez() throws Exception {
    UUID donanteId = crearDonante();
    long entidadId = crearEntidad("Hogar Ruta Individual");
    crearNecesidad(entidadId, "Aceite");
    UUID donacionId = crearDonacion(donanteId, "Aceite");
    asignarDesdePropuesta(donacionId, entidadId);
    assertEquals(
        200,
        request(
                "PATCH",
                "/api/v1/donaciones/" + donacionId + "/estado",
                "{\"estado\":\"LISTA_PARA_ENTREGAR\"}")
            .statusCode());

    HttpResponse<String> sinCamion =
        request(
            "PATCH",
            "/api/v1/donaciones/" + donacionId + "/estado",
            "{\"estado\":\"EN_TRASLADO\"}");
    assertEquals(400, sinCamion.statusCode(), sinCamion.body());

    int antes = mensajesEnviados.size();
    HttpResponse<String> response =
        request(
            "PATCH",
            "/api/v1/donaciones/" + donacionId + "/estado",
            "{\"estado\":\"EN_TRASLADO\",\"idCamion\":\"AC456DE\"}");

    assertEquals(200, response.statusCode(), response.body());
    Donacion donacion =
        createQuery("select d from Donacion d where d.id = :id", Donacion.class)
            .setParameter("id", donacionId)
            .getSingleResult();
    assertEquals("AC456DE", donacion.getIdCamion().orElseThrow());
    var nuevas = mensajesEnviados.subList(antes, antes + 2);
    assertEquals(2, nuevas.size());
    for (String mensaje : nuevas) {
      assertEquals(1, apariciones(mensaje, "https://mapa.donatrack.org/tracking/AC456DE"));
    }
  }

  private void asignarDesdePropuesta(UUID donacionId, long entidadId) throws Exception {
    assertEquals(
        201,
        request("POST", "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion", null)
            .statusCode());
    assertEquals(
        200,
        request(
                "PUT",
                "/api/v1/donaciones/" + donacionId + "/propuesta-asignacion",
                "{\"entidadBeneficiariaId\":" + entidadId + "}")
            .statusCode());
  }

  private String donanteJson(String nombre, String apellido, String email) {
    return "{\"tipoPersona\":\"HUMANA\",\"numeroDocumento\":\"30111222\",\"tipoDocumento\":\"DNI\",\"mediosDeContacto\":[{\"tipo\":\"EMAIL\",\"contacto\":\""
        + email
        + "\"}],\"contactoPredeterminado\":0,\"nombre\":\""
        + nombre
        + "\",\"apellido\":\""
        + apellido
        + "\",\"genero\":\"FEMENINO\",\"direccion\":\"Calle 123\"}";
  }

  private String necesidadJson(String subcategoria, int cantidad) {
    return "{\"tipo\":\"EXTRAORDINARIA\",\"descripcion\":\"Alimentos\",\"cantidadObjetivo\":"
        + cantidad
        + ",\"unidad\":\"KILOGRAMOS\",\"subcategoria\":\""
        + subcategoria
        + "\",\"categoria\":\"ALIMENTO\"}";
  }

  private HttpResponse<String> request(String method, String path, String body)
      throws IOException, InterruptedException {
    HttpRequest.BodyPublisher publisher =
        body == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body);
    HttpRequest request =
        HttpRequest.newBuilder(URI.create(baseUrl + path))
            .header("Content-Type", "application/json")
            .header("Cookie", sessionCookie)
            .method(method, publisher)
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private JsonNode json(HttpResponse<String> response) throws IOException {
    return mapper.readTree(response.body());
  }

  private int apariciones(String texto, String buscado) {
    return (texto.length() - texto.replace(buscado, "").length()) / buscado.length();
  }
}
