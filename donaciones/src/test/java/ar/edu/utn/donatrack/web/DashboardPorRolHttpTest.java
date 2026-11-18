package ar.edu.utn.donatrack.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import ar.edu.utn.donatrack.testsupport.EscenarioHttp;
import io.javalin.Javalin;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * El login es uno solo y cada rol llega a /dashboard. El dashboard y el navbar enlazan solo a las
 * rutas por recurso que ese rol puede usar, y cada una responde 200 con su sesión (#44).
 */
class DashboardPorRolHttpTest {
  /** Enlaces de páginas públicas que el layout muestra a cualquiera. */
  private static final Set<String> PUBLICAS =
      Set.of("/", "/entregas", "/legal", "/dashboard", "/DonaTrack.png", "/estilos.css");

  private static final Pattern HREF = Pattern.compile("href=\"(/[^\"#?]*)");

  private Javalin app;
  private EscenarioHttp escenario;

  @BeforeEach
  void start() throws Exception {
    app = ApiDePrueba.crear().start(0);
    escenario = new EscenarioHttp("http://localhost:" + app.port());
  }

  @AfterEach
  void stop() {
    app.stop();
  }

  @Test
  void losTresRolesIngresanPorElMismoLoginYVanAlDashboard() throws Exception {
    for (String[] rol :
        new String[][] {
          {"admin@donatrack.local", "admin123", "Administración"},
          {"donante@donatrack.local", "donante123", "Persona donante"},
          {"beneficiario@donatrack.local", "beneficiario123", "Entidad beneficiaria"}
        }) {
      HttpResponse<String> login =
          escenario.formulario("/login", Map.of("email", rol[0], "password", rol[1]), "");
      assertEquals(302, login.statusCode(), rol[0]);
      assertEquals("/dashboard", login.headers().firstValue("Location").get(), rol[0]);

      String dashboard = escenario.get("/dashboard", escenario.login(rol[0], rol[1])).body();
      assertTrue(dashboard.contains(rol[2]), rol[0]);
    }
  }

  @Test
  void elAdminSoloVeEnlacesASusRecursosYTodosResponden() throws Exception {
    String admin = escenario.login("admin@donatrack.local", "admin123");

    assertEnlacesDelDashboard(
        admin,
        Set.of(
            "/donaciones",
            "/vencidas",
            "/asignaciones",
            "/camiones",
            "/rutas",
            "/catalogo",
            "/necesidades",
            "/importaciones",
            "/admin/donantes",
            "/admin/entidades"));

    // El alta de donaciones se ofrece desde el listado, no desde el dashboard.
    assertTrue(escenario.get("/donaciones", admin).body().contains("href=\"/donaciones/nueva\""));
    assertEquals(200, escenario.get("/donaciones/nueva", admin).statusCode());
  }

  @Test
  void elDonanteSoloVeEnlacesASusRecursosYTodosResponden() throws Exception {
    String donante = escenario.login("donante@donatrack.local", "donante123");

    assertEnlacesDelDashboard(donante, Set.of("/donaciones", "/seguimiento", "/notificaciones"));
    assertFalse(escenario.get("/donaciones", donante).body().contains("/donaciones/nueva"));
  }

  @Test
  void laEntidadSoloVeEnlacesASusRecursosYTodosResponden() throws Exception {
    String entidad = escenario.login("beneficiario@donatrack.local", "beneficiario123");

    assertEnlacesDelDashboard(
        entidad,
        Set.of("/necesidades", "/recepciones", "/donaciones", "/seguimiento", "/notificaciones"));
    assertFalse(escenario.get("/donaciones", entidad).body().contains("/donaciones/nueva"));
  }

  @Test
  void elJavascriptDelPanelYaNoSeSirve() throws Exception {
    for (String recurso : new String[] {"/panel.js", "/panel/api.js", "/panel/donaciones.js"}) {
      assertEquals(404, escenario.get(recurso, "").statusCode(), recurso);
    }
  }

  @Test
  void unLoginFallidoConservaElCorreoPeroNoLaContrasena() throws Exception {
    HttpResponse<String> respuesta =
        escenario.formulario(
            "/login", Map.of("email", "alguien@example.org", "password", "secreta-123"), "");

    assertTrue(respuesta.body().contains("Correo o contraseña incorrectos."));
    assertTrue(respuesta.body().contains("value=\"alguien@example.org\""));
    assertFalse(respuesta.body().contains("secreta-123"));
  }

  @Test
  void losFormulariosNoPidenIdentificadoresATipear() throws Exception {
    String admin = escenario.login("admin@donatrack.local", "admin123");

    for (String seccion : new String[] {"/donaciones", "/necesidades", "/asignaciones"}) {
      String html = escenario.get(seccion, admin).body();
      assertFalse(html.contains("UUID"), seccion);
      assertFalse(html.contains("ID de"), seccion);
    }
    assertTrue(escenario.get("/asignaciones", admin).body().contains("id=\"select-donacion\""));
  }

  @Test
  void laEntidadCargaNecesidadesDeLaSuyaSinElegirla() throws Exception {
    long entidad = escenario.crearEntidad("Comedor Propio");
    String cookie = escenario.sesionDeEntidad(entidad, "propio@example.org");

    String html = escenario.get("/necesidades", cookie).body();

    assertTrue(html.contains("Comedor Propio"), html);
    assertFalse(html.contains("name=\"entidad\""), "no elige entidad");
    assertFalse(html.contains("name=\"entidadId\""), "ni la manda en el formulario");
    escenario.limpiar();
  }

  /**
   * El dashboard (tarjetas y navbar) enlaza exactamente a los recursos esperados, sin contar las
   * páginas públicas del layout, y cada enlace responde 200 con la sesión de ese rol.
   */
  private void assertEnlacesDelDashboard(String cookie, Set<String> esperados) throws Exception {
    HttpResponse<String> dashboard = escenario.get("/dashboard", cookie);
    assertEquals(200, dashboard.statusCode());

    Set<String> enlaces = new TreeSet<>();
    Matcher m = HREF.matcher(dashboard.body());
    while (m.find()) {
      if (!PUBLICAS.contains(m.group(1))) {
        enlaces.add(m.group(1));
      }
    }
    assertEquals(new TreeSet<>(esperados), enlaces);

    for (String ruta : enlaces) {
      assertEquals(200, escenario.get(ruta, cookie).statusCode(), ruta);
    }
  }
}
