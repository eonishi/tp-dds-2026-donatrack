package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp.Archivo;
import io.javalin.Javalin;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Rutas por recurso, alcance por sesión: la URL nombra el recurso, el rol sale de la sesión y
 * decide si se entra (403) y qué se ve. Un recurso ajeno da 404 y las rutas viejas ya no existen.
 */
class RutasPorRecursoHttpTest {
  private Javalin app;
  private EscenarioHttp escenario;
  private UUID donacion;
  private String admin;
  private String sofia;
  private String bruno;
  private String comedor;
  private String otraEntidad;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
    UUID donanteSofia = escenario.crearDonante("Sofía", "30111222", "sofia@example.org");
    UUID donanteBruno = escenario.crearDonante("Bruno", "30111333", "bruno@example.org");
    long entidad = escenario.crearEntidad("Comedor Los Pibes");
    long ajena = escenario.crearEntidad("Hogar Ajeno");
    escenario.crearNecesidad(entidad, "Arroz");
    donacion = escenario.crearDonacion(donanteSofia, "Arroz");
    escenario.llevarATraslado(donacion, entidad);
    admin = escenario.admin();
    sofia = escenario.sesionDeDonante(donanteSofia, "sofia@example.org");
    bruno = escenario.sesionDeDonante(donanteBruno, "bruno@example.org");
    comedor = escenario.sesionDeEntidad(entidad, "comedor@example.org");
    otraEntidad = escenario.sesionDeEntidad(ajena, "hogar@example.org");
  }

  @AfterEach
  void stop() {
    escenario.limpiar();
    app.stop();
  }

  @Test
  void avisosYSeguimientoSonDeDonantesYEntidadesNoDeLaAdministracion() throws Exception {
    for (String ruta : List.of("/notificaciones", "/seguimiento", "/seguimiento/posiciones")) {
      assertEquals(200, escenario.get(ruta, sofia).statusCode(), ruta);
      assertEquals(200, escenario.get(ruta, comedor).statusCode(), ruta);
      assertEquals(403, escenario.get(ruta, admin).statusCode(), ruta);
    }
  }

  @Test
  void cadaUnoSigueSoloSusEntregasYLeeSoloSusAvisos() throws Exception {
    assertEquals(1, escenario.leer(escenario.get("/seguimiento/posiciones", sofia)).size());
    assertEquals(1, escenario.leer(escenario.get("/seguimiento/posiciones", comedor)).size());
    assertEquals(0, escenario.leer(escenario.get("/seguimiento/posiciones", bruno)).size());
    assertEquals(0, escenario.leer(escenario.get("/seguimiento/posiciones", otraEntidad)).size());

    // Control positivo: sin él, las negaciones de abajo pasarían aunque no hubiera avisos.
    assertTrue(escenario.get("/notificaciones", sofia).body().contains("Comedor Los Pibes"));
    assertTrue(escenario.get("/notificaciones", comedor).body().contains("Se ha asignado"));
    assertFalse(
        escenario.get("/notificaciones", bruno).body().contains("Comedor Los Pibes"),
        "los avisos de Sofía no le llegan a Bruno");
    assertFalse(
        escenario.get("/notificaciones", otraEntidad).body().contains("Se ha asignado"),
        "los avisos del comedor no le llegan a otra entidad");
  }

  @Test
  void lasRecepcionesSonSoloDeLasEntidades() throws Exception {
    assertEquals(200, escenario.get("/recepciones", comedor).statusCode());
    assertEquals(403, escenario.get("/recepciones", sofia).statusCode());
    assertEquals(403, escenario.get("/recepciones", admin).statusCode());
  }

  @Test
  void unaRecepcionAjenaNoExisteParaOtraEntidad() throws Exception {
    List<Archivo> foto =
        List.of(new Archivo("fotos", "foto.png", "image/png", EscenarioHttp.png()));
    assertEquals(
        404,
        escenario
            .subir("/recepciones/" + donacion + "/confirmacion", foto, otraEntidad)
            .statusCode());
    assertEquals(
        404,
        escenario
            .formulario(
                "/recepciones/" + donacion + "/falla",
                Map.of("motivo", "No llegó nada"),
                otraEntidad)
            .statusCode());
    assertEquals("EN_TRASLADO", escenario.estado(donacion));
  }

  @Test
  void lasPantallasDeOperacionSonSoloDeLaAdministracion() throws Exception {
    for (String ruta : List.of("/vencidas", "/asignaciones", "/camiones", "/importaciones")) {
      assertEquals(200, escenario.get(ruta, admin).statusCode(), ruta);
      assertEquals(403, escenario.get(ruta, sofia).statusCode(), ruta);
      assertEquals(403, escenario.get(ruta, comedor).statusCode(), ruta);
    }
  }

  @Test
  void lasRutasViejasYaNoExisten() throws Exception {
    Map<String, String> paginas =
        Map.ofEntries(
            Map.entry("/donante/notificaciones", sofia),
            Map.entry("/donante/seguimiento", sofia),
            Map.entry("/donante/seguimiento/posiciones", sofia),
            Map.entry("/entidad/notificaciones", comedor),
            Map.entry("/entidad/seguimiento", comedor),
            Map.entry("/entidad/seguimiento/posiciones", comedor),
            Map.entry("/entidad/recepciones", comedor),
            Map.entry("/admin/vencidas", admin),
            Map.entry("/admin/asignaciones", admin),
            Map.entry("/admin/camiones", admin),
            Map.entry("/admin/importar", admin),
            Map.entry("/perfil", admin));
    paginas.forEach(
        (ruta, cookie) -> {
          try {
            assertEquals(404, escenario.get(ruta, cookie).statusCode(), ruta);
          } catch (Exception e) {
            throw new AssertionError(ruta, e);
          }
        });

    Map<String, String> acciones =
        Map.of(
            "/entidad/recepciones/" + donacion + "/confirmar",
            comedor,
            "/entidad/recepciones/" + donacion + "/reportar",
            comedor,
            "/admin/vencidas",
            admin,
            "/admin/asignaciones",
            admin,
            "/admin/camiones",
            admin,
            "/admin/importar",
            admin);
    for (Map.Entry<String, String> accion : acciones.entrySet()) {
      assertEquals(
          404,
          escenario.formulario(accion.getKey(), Map.of(), accion.getValue()).statusCode(),
          accion.getKey());
    }
    assertEquals("EN_TRASLADO", escenario.estado(donacion));
  }
}
