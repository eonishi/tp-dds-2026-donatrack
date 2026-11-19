package ar.edu.utn.donatrack.web;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.domain.donaciones.AdministracionDonaciones;
import ar.edu.utn.donatrack.domain.donaciones.CargaDonacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.donantes.DonantesRepository;
import ar.edu.utn.donatrack.domain.flota.FlotaLogistica;
import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion;
import ar.edu.utn.donatrack.domain.importacion.ImportadorDonantes;
import ar.edu.utn.donatrack.domain.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import ar.edu.utn.donatrack.domain.propuestas.ServicioMatchmakingDonaciones;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import ar.edu.utn.donatrack.web.admin.AsignacionesController;
import ar.edu.utn.donatrack.web.admin.CamionesController;
import ar.edu.utn.donatrack.web.admin.CatalogoController;
import ar.edu.utn.donatrack.web.admin.ImportacionesController;
import ar.edu.utn.donatrack.web.admin.LogisticaController;
import ar.edu.utn.donatrack.web.admin.VencidasController;
import ar.edu.utn.donatrack.web.cuenta.AlcanceCuenta;
import ar.edu.utn.donatrack.web.cuenta.CuentaController;
import ar.edu.utn.donatrack.web.donaciones.AlcanceDonaciones;
import ar.edu.utn.donatrack.web.donaciones.CargaDonacionesController;
import ar.edu.utn.donatrack.web.donaciones.DonacionesController;
import ar.edu.utn.donatrack.web.necesidades.NecesidadesController;
import ar.edu.utn.donatrack.web.soporte.Seguimiento;
import java.time.Clock;

/** Arma los controllers de las vistas web autenticadas y registra sus rutas. */
public final class RutasWeb {
  private final CuentaController cuenta;
  private final CargaDonacionesController cargaDonaciones;
  private final DonacionesController donacionesVistas;
  private final NecesidadesController necesidades;
  private final VencidasController vencidas;
  private final AsignacionesController asignaciones;
  private final CamionesController camiones;
  private final ImportacionesController importaciones;
  private final CatalogoController catalogo;
  private final LogisticaController logistica;

  public RutasWeb(
      DonacionesRepository donaciones,
      DonantesRepository donantes,
      CargaDonacion cargaDonacion,
      BeneficiariosRepository entidades,
      SubcategoriasRepository subcategorias,
      PropuestaRepository propuestas,
      ServicioMatchmakingDonaciones matchmaking,
      ServicioNotificaciones notificaciones,
      AdministracionDonaciones administracionDonaciones,
      FotosRecepcion fotos,
      BandejaNotificacionesRepository bandeja,
      PosicionesCamiones posiciones,
      FlotaLogistica flota,
      ImportadorDonantes importador,
      Clock clock) {
    Seguimiento seguimiento = new Seguimiento(posiciones);
    this.cuenta =
        new CuentaController(new AlcanceCuenta.PorRol(donaciones, bandeja), bandeja, seguimiento);
    this.cargaDonaciones = new CargaDonacionesController(donantes, subcategorias, cargaDonacion);
    this.donacionesVistas =
        new DonacionesController(
            new AlcanceDonaciones.PorRol(donaciones),
            subcategorias,
            seguimiento,
            administracionDonaciones,
            fotos);
    this.necesidades = new NecesidadesController(entidades, subcategorias);
    this.catalogo = new CatalogoController(subcategorias);
    this.logistica = new LogisticaController(flota);
    this.vencidas = new VencidasController(donaciones, propuestas, clock);
    this.asignaciones =
        new AsignacionesController(
            donaciones, entidades, propuestas, matchmaking, notificaciones, clock);
    this.camiones = new CamionesController(flota);
    this.importaciones = new ImportacionesController(importador);
  }

  public void routes() {
    cuenta.routes();
    // Antes que /donaciones/{id}, para que /donaciones/nueva no se tome como un id.
    cargaDonaciones.routes();
    donacionesVistas.routes();
    necesidades.routes();
    vencidas.routes();
    asignaciones.routes();
    camiones.routes();
    importaciones.routes();
    catalogo.routes();
    logistica.routes();
  }
}
