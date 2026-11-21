package ar.edu.utn.donatrack.logistica.domain.planificacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ar.edu.utn.donatrack.logistica.domain.monitoreo.Coordenadas;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DonacionPlanificableTest {

  @Test
  void noLlevaMedidasDeCarga() {
    List<String> componentes =
        Arrays.stream(DonacionPlanificable.class.getRecordComponents())
            .map(RecordComponent::getName)
            .toList();

    assertEquals(
        List.of("idDonacion", "idEntidadBeneficiaria", "direccionDestino", "coordenadas"),
        componentes);
  }

  @Test
  void rechazaCamposNulos() {
    UUID id = UUID.randomUUID();
    Coordenadas coordenadas = new Coordenadas(-34.6, -58.4);

    assertThrows(
        NullPointerException.class, () -> new DonacionPlanificable(null, 1L, "Dir", coordenadas));
    assertThrows(
        NullPointerException.class, () -> new DonacionPlanificable(id, null, "Dir", coordenadas));
    assertThrows(
        NullPointerException.class, () -> new DonacionPlanificable(id, 1L, null, coordenadas));
    assertThrows(NullPointerException.class, () -> new DonacionPlanificable(id, 1L, "Dir", null));
  }

  @Test
  void donacionAsignadaRechazaCamposNulos() {
    assertThrows(NullPointerException.class, () -> new DonacionAsignada(null, 1L));
    assertThrows(NullPointerException.class, () -> new DonacionAsignada(UUID.randomUUID(), null));
  }
}
