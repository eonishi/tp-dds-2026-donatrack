package ar.edu.utn.donatrack.logistica.domain.planificacion;

import java.util.Objects;
import java.util.UUID;

/**
 * Donación en {@code ASIGNACION_REALIZADA} tal como la lista el microservicio de donaciones: solo
 * su identificador y la entidad beneficiaria de destino.
 *
 * <p>Alcanza para validar el resultado del planificador. La dirección y las coordenadas se piden
 * aparte, una vez por entidad, con {@link DonacionesRemotas#ubicar(java.util.List)}.
 *
 * @param idDonacion identificador de la donación (campo {@code id} de {@code DonacionResponse}; no
 *     nulo)
 * @param idEntidadBeneficiaria entidad beneficiaria de destino (campo {@code
 *     entidadBeneficiariaId}; no nula)
 */
public record DonacionAsignada(UUID idDonacion, Long idEntidadBeneficiaria) {

  public DonacionAsignada {
    Objects.requireNonNull(idDonacion, "idDonacion no debe ser null");
    Objects.requireNonNull(idEntidadBeneficiaria, "idEntidadBeneficiaria no debe ser null");
  }
}
