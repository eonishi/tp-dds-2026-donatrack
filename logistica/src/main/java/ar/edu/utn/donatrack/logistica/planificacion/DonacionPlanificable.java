package ar.edu.utn.donatrack.logistica.planificacion;

import ar.edu.utn.donatrack.logistica.monitoreo.Coordenadas;
import java.util.Objects;
import java.util.UUID;

/**
 * Donación con los datos que necesita el planificador externo.
 *
 * <p>Se arma a partir de una {@link DonacionAsignada} y de la ubicación de su entidad beneficiaria
 * ({@code GET /api/v1/beneficiarias/{id}/ubicacion}): alcanza con los identificadores, la dirección
 * de destino y las coordenadas, sin conocer el objeto Donacion completo. Peso y volumen de las
 * donaciones no se usan.
 *
 * @param idDonacion identificador de la donación (no nulo)
 * @param idEntidadBeneficiaria entidad beneficiaria de destino (no nula)
 * @param direccionDestino dirección donde se entrega (no nula)
 * @param coordenadas coordenadas del destino (no nulas)
 */
public record DonacionPlanificable(
    UUID idDonacion, Long idEntidadBeneficiaria, String direccionDestino, Coordenadas coordenadas) {

  public DonacionPlanificable {
    Objects.requireNonNull(idDonacion, "idDonacion no debe ser null");
    Objects.requireNonNull(idEntidadBeneficiaria, "idEntidadBeneficiaria no debe ser null");
    Objects.requireNonNull(direccionDestino, "direccionDestino no debe ser null");
    Objects.requireNonNull(coordenadas, "coordenadas no debe ser null");
  }
}
