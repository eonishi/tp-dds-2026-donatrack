package ar.edu.utn.donatrack.api;

import static io.javalin.apibuilder.ApiBuilder.path;

import ar.edu.utn.donatrack.api.controller.DonacionController;
import ar.edu.utn.donatrack.api.controller.DonanteController;
import ar.edu.utn.donatrack.api.controller.EntidadController;
import ar.edu.utn.donatrack.api.controller.MatchmakingController;
import ar.edu.utn.donatrack.api.controller.NecesidadController;
import ar.edu.utn.donatrack.api.controller.SubcategoriasController;
import ar.edu.utn.donatrack.api.controller.UsuarioController;
import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.donaciones.AdministracionDonaciones;
import ar.edu.utn.donatrack.domain.donaciones.CargaDonacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.donantes.DonantesRepository;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import ar.edu.utn.donatrack.domain.propuestas.ServicioMatchmakingDonaciones;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import ar.edu.utn.donatrack.security.AuthService;
import java.time.Clock;

/** Arma los controllers de la API REST y registra sus rutas bajo {@code /api/v1}. */
public final class RutasApi {
  private final DonanteController donantes;
  private final EntidadController entidades;
  private final NecesidadController necesidades;
  private final DonacionController donaciones;
  private final SubcategoriasController subcategorias;
  private final MatchmakingController matchmaking;
  private final UsuarioController usuarios;

  public RutasApi(
      DonacionesRepository donaciones,
      DonantesRepository donantes,
      BeneficiariosRepository entidades,
      SubcategoriasRepository subcategorias,
      PropuestaRepository propuestas,
      CargaDonacion cargaDonacion,
      AdministracionDonaciones administracionDonaciones,
      ServicioMatchmakingDonaciones matchmaking,
      ServicioNotificaciones notificaciones,
      PosicionesCamiones posiciones,
      AuthService authService,
      Clock clock) {
    this.donantes = new DonanteController(donantes, donaciones, notificaciones);
    this.entidades = new EntidadController(entidades, donaciones);
    this.necesidades = new NecesidadController(entidades, subcategorias);
    this.donaciones =
        new DonacionController(
            donaciones,
            donantes,
            propuestas,
            cargaDonacion,
            administracionDonaciones,
            subcategorias,
            posiciones);
    this.subcategorias = new SubcategoriasController(subcategorias);
    this.matchmaking =
        new MatchmakingController(matchmaking, donaciones, entidades, notificaciones, clock);
    this.usuarios = new UsuarioController(authService, donantes, entidades);
  }

  public void routes() {
    path(
        "/api/v1",
        () -> {
          donantes.routes();
          entidades.routes();
          necesidades.routes();
          donaciones.routes();
          subcategorias.routes();
          matchmaking.routes();
          usuarios.routes();
        });
  }
}
