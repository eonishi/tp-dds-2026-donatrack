package ar.edu.utn.donatrack.domain.donaciones;

import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.donantes.Donante;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class CargaDonacion {
  private final DonacionesRepository donacionesRepository;

  public CargaDonacion(DonacionesRepository donacionesRepository) {
    this.donacionesRepository =
        Objects.requireNonNull(donacionesRepository, "donacionesRepository no puede ser null");
  }

  public List<Donacion> cargarDonacion(Donante donante, List<Bien> bienes) {
    return bienes.stream()
        .collect(Collectors.groupingBy(Bien::segmento, LinkedHashMap::new, Collectors.toList()))
        .values()
        .stream()
        .map(
            bienesDeClave -> {
              Donacion donacion = new Donacion(donante, bienesDeClave);
              donacionesRepository.addDonacion(donacion);
              return donacion;
            })
        .toList();
  }
}
