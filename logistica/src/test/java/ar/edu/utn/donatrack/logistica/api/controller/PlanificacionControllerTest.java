package ar.edu.utn.donatrack.logistica.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.utn.donatrack.logistica.domain.flota.Camion;
import ar.edu.utn.donatrack.logistica.domain.flota.CamionRepository;
import ar.edu.utn.donatrack.logistica.domain.planificacion.DonacionAsignada;
import ar.edu.utn.donatrack.logistica.domain.planificacion.DonacionesRemotas;
import ar.edu.utn.donatrack.logistica.domain.planificacion.PlanificadorRutas;
import ar.edu.utn.donatrack.logistica.domain.planificacion.ServicioPlanificacionRutas;
import ar.edu.utn.donatrack.logistica.domain.rutas.Ruta;
import ar.edu.utn.donatrack.logistica.domain.rutas.RutaRepository;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import io.javalin.Javalin;
import io.javalin.testtools.JavalinTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

public class PlanificacionControllerTest implements SimplePersistenceTest {

  private static final String PATENTE = "AB123CD";
  private static final long ENTIDAD_ID = 45L;
  private static final String DIRECCION = "Av. Mitre 750";

  private RutaRepository rutaRepo;
  private CamionRepository camionRepo;
  private DonacionesRemotas donacionesRemotas;
  private PlanificacionController controlador;
  private Javalin app;

  private UUID loteId;
  private UUID donacionId;

  @BeforeEach
  public void setUp() {
    rutaRepo = new RutaRepository();
    camionRepo = new CamionRepository();
    donacionesRemotas = Mockito.mock(DonacionesRemotas.class);
    loteId = UUID.randomUUID();
    donacionId = UUID.randomUUID();

    // El callback no depende de que este proceso haya enviado el lote: en producción lo envía el
    // runner, que es otro proceso.
    PlanificadorRutas planificadorRutas = lote -> loteId;
    ServicioPlanificacionRutas servicio =
        new ServicioPlanificacionRutas(
            donacionesRemotas,
            camionRepo,
            planificadorRutas,
            rutaRepo,
            "http://logistica.test/logistica/planificacion/callback");
    controlador = new PlanificacionController(servicio, camionRepo);

    // El repositorio ya no abre ninguna transacción por su cuenta y acá no hay una previa, así
    // que el test es el dueño legítimo de esta unidad de trabajo. La confirmación además hace
    // visible el camión para el hilo que atiende el callback.
    Camion camionPrueba = new Camion(PATENTE, 20.0, 2.5, 10000.0);
    withTransaction(() -> camionRepo.agregar(camionPrueba));

    when(donacionesRemotas.listarEnAsignacionRealizada()).thenReturn(List.of(crearAsignada()));

    app =
        Javalin.create().post("/logistica/planificacion/callback", controlador::procesarResultado);
  }

  @AfterEach
  void limpiarPersistencia() {
    // Las solicitudes HTTP confirman sus propias transacciones, a diferencia de las pruebas
    // transaccionales que revierten: se borran las rutas y los camiones confirmados por el
    // controlador para que no contaminen los conteos de las demás pruebas. Las rutas van primero
    // porque referencian al camión. Después se limpia el contexto para que el próximo test no
    // reutilice una instancia administrada con el mismo id.
    withTransaction(
        () -> {
          createQuery("select r from Ruta r", Ruta.class).getResultList().forEach(this::remove);
          entityManager().flush();
          createQuery("select c from Camion c", Camion.class).getResultList().forEach(this::remove);
        });
    entityManager().clear();
  }

  @Test
  public void testCallbackSinLoteEnviadoPorEsteProcesoDevuelve200YCreaLaRuta() {
    JavalinTest.test(
        app,
        (server, client) -> {
          var response =
              client.post("/logistica/planificacion/callback", json(PATENTE, donacionId));

          assertEquals(200, response.code());
          assertEquals(1, rutaRepo.listarTodas().size(), "Debería haberse creado 1 ruta");
          verify(donacionesRemotas).notificarListaParaEntregar(List.of(donacionId));
          // El callback valida con la lista (id y entidad): no consulta las entidades.
          verify(donacionesRemotas, never()).ubicar(anyList());
        });
  }

  @Test
  public void testCallbackRepetidoDevuelve400YNoDuplicaLaRuta() {
    JavalinTest.test(
        app,
        (server, client) -> {
          var primera = client.post("/logistica/planificacion/callback", json(PATENTE, donacionId));
          assertEquals(200, primera.code());

          // Después del primer callback la donación ya no está en ASIGNACION_REALIZADA.
          when(donacionesRemotas.listarEnAsignacionRealizada()).thenReturn(List.of());
          var repetida =
              client.post("/logistica/planificacion/callback", json(PATENTE, donacionId));

          assertEquals(400, repetida.code());
          assertEquals(1, rutaRepo.listarTodas().size(), "No debería duplicarse la ruta");
          verify(donacionesRemotas, times(1)).notificarListaParaEntregar(anyList());
        });
  }

  @Test
  public void testCallbackConCamionInexistenteDevuelve400() {
    JavalinTest.test(
        app,
        (server, client) -> {
          var response =
              client.post("/logistica/planificacion/callback", json("FALSO99", donacionId));

          assertEquals(400, response.code());
          assertEquals(0, rutaRepo.listarTodas().size(), "No debería crearse ninguna ruta");
          verify(donacionesRemotas, never()).notificarListaParaEntregar(anyList());
        });
  }

  @Test
  public void testCallbackConDonacionQueNoEstaEnAsignacionRealizadaDevuelve400() {
    JavalinTest.test(
        app,
        (server, client) -> {
          UUID ajena = UUID.randomUUID();
          var response = client.post("/logistica/planificacion/callback", json(PATENTE, ajena));

          assertEquals(400, response.code());
          assertEquals(0, rutaRepo.listarTodas().size(), "No debería crearse ninguna ruta");
          verify(donacionesRemotas, never()).notificarListaParaEntregar(anyList());
        });
  }

  @Test
  public void testCallbackSiFallaElAvisoADonacionesNoCreaRutas() {
    doThrow(new RuntimeException("Error HTTP 400"))
        .when(donacionesRemotas)
        .notificarListaParaEntregar(anyList());
    JavalinTest.test(
        app,
        (server, client) -> {
          var response =
              client.post("/logistica/planificacion/callback", json(PATENTE, donacionId));

          assertEquals(500, response.code());
          assertEquals(0, rutaRepo.listarTodas().size(), "No debería crearse ninguna ruta");
        });
  }

  @Test
  public void testCallbackConBodyNoJsonDevuelve400() {
    JavalinTest.test(
        app,
        (server, client) -> {
          var response = client.post("/logistica/planificacion/callback", "esto no es json");

          assertEquals(400, response.code());
          assertEquals(0, rutaRepo.listarTodas().size(), "No debería crearse ninguna ruta");
        });
  }

  private String json(String patente, UUID idDonacion) {
    return """
        {
          "loteId": "%s",
          "rutas": {
            "%s": [
              {
                "entidadBeneficiariaId": %d,
                "direccion": "%s",
                "donaciones": ["%s"]
              }
            ]
          }
        }
        """
        .formatted(loteId, patente, ENTIDAD_ID, DIRECCION, idDonacion);
  }

  private DonacionAsignada crearAsignada() {
    return new DonacionAsignada(donacionId, ENTIDAD_ID);
  }
}
