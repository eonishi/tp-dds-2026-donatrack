package ar.edu.utn.donatrack.web.controller;

import ar.edu.utn.donatrack.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.donaciones.AdministracionDonaciones;
import ar.edu.utn.donatrack.donaciones.CargaDonacion;
import ar.edu.utn.donatrack.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.donantes.DonantesRepository;
import ar.edu.utn.donatrack.flota.FlotaLogistica;
import ar.edu.utn.donatrack.fotos.FotosRecepcion;
import ar.edu.utn.donatrack.importacion.ImportadorDonantes;
import ar.edu.utn.donatrack.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.propuestas.PropuestaRepository;
import ar.edu.utn.donatrack.propuestas.ServicioMatchmakingDonaciones;
import ar.edu.utn.donatrack.seguimiento.PosicionesCamiones;
import java.time.Clock;

/** Arma los controllers de las vistas web autenticadas y registra sus rutas. */
public final class RutasWeb {
  private final CuentaVistasController cuenta;
  private final CargaDonacionesVistasController cargaDonaciones;
  private final DonacionesVistasController donacionesVistas;
  private final NecesidadesVistasController necesidades;
  private final VencidasController vencidas;
  private final AsignacionesController asignaciones;
  private final CamionesController camiones;
  private final ImportacionesController importaciones;
  private final CatalogoVistasController catalogo;
  private final LogisticaVistasController logistica;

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
        new CuentaVistasController(
            new AlcanceCuenta.PorRol(donaciones, bandeja), bandeja, seguimiento);
    this.cargaDonaciones =
        new CargaDonacionesVistasController(donantes, subcategorias, cargaDonacion);
    this.donacionesVistas =
        new DonacionesVistasController(
            new AlcanceDonaciones.PorRol(donaciones),
            subcategorias,
            seguimiento,
            administracionDonaciones,
            fotos);
    this.necesidades = new NecesidadesVistasController(entidades, subcategorias);
    this.catalogo = new CatalogoVistasController(subcategorias);
    this.logistica = new LogisticaVistasController(flota);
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
