package ar.edu.utn.donatrack.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import ar.edu.utn.donatrack.demo.DemoDataset;
import ar.edu.utn.donatrack.testsupport.ApiDePrueba;
import io.javalin.Javalin;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

class LoginCuentasDemoHttpTest {
  @Test
  void sinDatosDemoHabilitadosElLoginNoMuestraCuentasDePrueba() throws Exception {
    assertFalse(
        DemoDataset.instancia().estaHabilitado(), "las pruebas corren sin DONATRACK_DEMO_DATA");
    Javalin app = ApiDePrueba.crear().start(0);
    try {
      HttpResponse<String> response =
          HttpClient.newHttpClient()
              .send(
                  HttpRequest.newBuilder(URI.create("http://localhost:" + app.port() + "/login"))
                      .GET()
                      .build(),
                  HttpResponse.BodyHandlers.ofString());

      assertEquals(200, response.statusCode());
      assertFalse(response.body().contains("Cuentas de prueba"));
      assertFalse(response.body().contains(DemoDataset.PASSWORD));
      DemoDataset.EMAILS.forEach(email -> assertFalse(response.body().contains(email), email));
    } finally {
      app.stop();
    }
  }
}
