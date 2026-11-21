package ar.edu.utn.donatrack.logistica.domain.planificacion;

import java.util.List;
import java.util.UUID;

/**
 * Puerto de logística hacia el microservicio de donaciones.
 *
 * <p>Logística no puede depender de los repositorios de donaciones (viven en el otro servicio), así
 * que declara acá lo único que necesita de él: las donaciones listas para planificar y el aviso de
 * cambio de estado cuando las rutas quedan armadas. El adaptador REST de la integración implementa
 * este puerto con los endpoints del contrato.
 */
public interface DonacionesRemotas {

  /**
   * Lista las donaciones listas para armar rutas, solo con su id y su entidad beneficiaria.
   *
   * <p>No consulta las entidades: sirve tanto para armar el lote como para validar el resultado del
   * planificador sin hacer una llamada por entidad.
   *
   * @return las donaciones en estado {@code ASIGNACION_REALIZADA}
   */
  List<DonacionAsignada> listarEnAsignacionRealizada();

  /**
   * Completa las donaciones con la dirección y las coordenadas de su entidad beneficiaria.
   *
   * <p>Consulta cada entidad distinta una sola vez. Una entidad sin coordenadas o sin dirección se
   * saltea: sus donaciones no se devuelven, se registra en el log y se sigue con las demás.
   *
   * @param donaciones donaciones a ubicar (no nulo)
   * @return las donaciones cuya entidad está ubicada, en el orden recibido
   */
  List<DonacionPlanificable> ubicar(List<DonacionAsignada> donaciones);

  /**
   * Notifica que las donaciones indicadas pasaron a {@code LISTA_PARA_ENTREGAR}.
   *
   * @param donaciones identificadores de las donaciones planificadas (no nulo)
   */
  void notificarListaParaEntregar(List<UUID> donaciones);

  void notificarInicioTraslado(List<UUID> donaciones, String idCamion);
}
