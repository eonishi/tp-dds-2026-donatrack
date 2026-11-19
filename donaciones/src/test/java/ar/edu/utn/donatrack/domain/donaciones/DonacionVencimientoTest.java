package ar.edu.utn.donatrack.domain.donaciones;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.EstadoUso;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.UnidadMedida;
import ar.edu.utn.donatrack.domain.donantes.Donante;
import ar.edu.utn.donatrack.domain.donantes.Genero;
import ar.edu.utn.donatrack.domain.donantes.MedioDeContacto;
import ar.edu.utn.donatrack.domain.donantes.PersonaHumana;
import ar.edu.utn.donatrack.domain.donantes.TipoDocumento;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class DonacionVencimientoTest {

  private static final LocalDate HOY = LocalDate.of(2026, 11, 15);

  private static Donacion donacionQueVence(LocalDate fechaVencimiento) {
    Bien bien =
        new Bien(
            "Leche",
            "",
            1.0,
            UnidadMedida.UNIDADES,
            fechaVencimiento,
            EstadoUso.NO_APLICA,
            new SubCategoria("Leche", Categoria.ALIMENTO));
    Donante donante =
        new PersonaHumana(
            MedioDeContacto.correo("test@test.com"),
            "Juan",
            "Perez",
            "12345678",
            TipoDocumento.DNI,
            Genero.MASCULINO,
            "Calle Falsa 123");
    return new Donacion(donante, List.of(bien));
  }

  @Test
  void estaVencidaSiSuFechaDeVencimientoYaPaso() {
    assertTrue(donacionQueVence(HOY.minusDays(1)).estaVencida(HOY));
  }

  @Test
  void noEstaVencidaSiVenceHoy() {
    assertFalse(donacionQueVence(HOY).estaVencida(HOY));
  }

  @Test
  void noEstaVencidaSiVenceEnElFuturo() {
    assertFalse(donacionQueVence(HOY.plusDays(1)).estaVencida(HOY));
  }

  @Test
  void noEstaVencidaSiNoEsPerecedera() {
    assertFalse(donacionQueVence(null).estaVencida(HOY));
  }
}
