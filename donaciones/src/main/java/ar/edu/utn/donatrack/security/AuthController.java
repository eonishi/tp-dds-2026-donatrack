package ar.edu.utn.donatrack.security;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.demo.DemoDataset;
import io.javalin.http.Context;
import io.javalin.security.RouteRole;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class AuthController {
  private final AuthService authService;

  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  // Cualquier persona con sesión, sea cual sea su rol.
  private static final RouteRole[] CON_SESION = {Role.ADMIN, Role.DONANTE, Role.BENEFICIARIO};

  public void routes() {
    get("/login", this::loginPage);
    post("/login", this::login);
    post("/logout", this::logout);
    get("/dashboard", this::dashboard, CON_SESION);
  }

  private void loginPage(Context ctx) {
    if (authService.currentUser(ctx).isPresent()) {
      ctx.redirect("/dashboard");
      return;
    }
    ctx.render("login", modeloLogin("", ""));
  }

  private void login(Context ctx) {
    String email = ctx.formParam("email");
    String password = ctx.formParam("password");
    Optional<Usuario> usuario = authService.login(ctx, email, password);
    if (usuario.isEmpty()) {
      // Se conserva el correo para no tener que reescribirlo; la contraseña nunca vuelve.
      ctx.render("login", modeloLogin("Correo o contraseña incorrectos.", email));
      return;
    }
    ctx.redirect("/dashboard");
  }

  // Las cuentas de prueba solo se muestran si DemoDataset está habilitado (y por ende cargado).
  private static Map<String, Object> modeloLogin(String error, String email) {
    Map<String, Object> modelo = new HashMap<>();
    modelo.put("error", error);
    modelo.put("email", email == null ? "" : email);
    if (DemoDataset.instancia().estaHabilitado()) {
      modelo.put("cuentasDemo", DemoDataset.CUENTAS);
      modelo.put("passwordDemo", DemoDataset.PASSWORD);
    }
    return modelo;
  }

  private void logout(Context ctx) {
    authService.logout(ctx);
    ctx.redirect("/");
  }

  private void dashboard(Context ctx) {
    ctx.render("dashboard", Map.of("usuario", ControlDeAcceso.usuarioObligatorio(ctx)));
  }
}
