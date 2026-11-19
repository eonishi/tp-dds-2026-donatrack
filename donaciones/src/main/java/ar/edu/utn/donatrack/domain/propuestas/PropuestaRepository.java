package ar.edu.utn.donatrack.domain.propuestas;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import java.util.List;
import java.util.Optional;

public interface PropuestaRepository {
  Optional<PropuestaDeAsignacion> findPendingByDonacion(Donacion donacion);

  List<PropuestaDeAsignacion> findAllPending();

  void save(PropuestaDeAsignacion propuesta);

  void remove(Donacion donacion);
}
