package ar.edu.utn.donatrack.domain.donaciones;

import static ar.edu.utn.donatrack.testsupport.FabricaDePrueba.notificacionesDescartadas;
import static ar.edu.utn.donatrack.testsupport.FabricaDePrueba.nuevaEntidad;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.bienes.Bien;
import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.EstadoUso;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.UnidadMedida;
import ar.edu.utn.donatrack.domain.donaciones.AdministracionDonaciones.Transicion;
import ar.edu.utn.donatrack.domain.donantes.Genero;
import ar.edu.utn.donatrack.domain.donantes.MedioDeContacto;
import ar.edu.utn.donatrack.domain.donantes.PersonaHumana;
import ar.edu.utn.donatrack.domain.donantes.TipoDocumento;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaDeAsignacion;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * El cambio de estado que comparten la API y la vista de la administración. Los destinos que ofrece
 * el formulario tienen que ser exactamente los que el dominio acepta.
 */
class AdministracionDonacionesTest {
  private final List<Donacion> propuestasBorradas = new ArrayList<>();
  private final AdministracionDonaciones administracion =
      new AdministracionDonaciones(
          new DonacionesRepository(), new PropuestasQueAnotan(), notificacionesDescartadas());

  @Test
  void losDestinosPosiblesSonLosQueElDominioAceptaDesdeCadaEstado() {
    for (EstadoDonacion actual : EstadoDonacion.values()) {
      for (EstadoDonacion destino : EstadoDonacion.values()) {
        Donacion donacion = donacionEn(actual);
        boolean ofrecido = AdministracionDonaciones.destinosPosibles(actual).contains(destino);
        boolean aceptado;
        try {
          administracion.aplicar(
              new Transicion(donacion, destino, "AF123ZZ", "Nadie recibió"), evento -> {});
          aceptado = true;
        } catch (IllegalArgumentException | IllegalStateException e) {
          aceptado = false;
        }
        assertEquals(ofrecido, aceptado, actual + " → " + destino);
        if (aceptado) {
          assertEquals(destino, donacion.getEstado());
        }
      }
    }
  }

  @Test
  void laAsignacionNoSeHacePorCambioDeEstado() {
    Donacion donacion = donacionEn(EstadoDonacion.EN_DEPOSITO);

    var error =
        assertThrows(
            AdministracionDonaciones.EstadoNoPermitido.class,
            () ->
                administracion.aplicar(
                    new Transicion(donacion, EstadoDonacion.ASIGNACION_REALIZADA, null, null),
                    evento -> {}));

    assertEquals("Estado no permitido.", error.getMessage());
    assertEquals(EstadoDonacion.EN_DEPOSITO, donacion.getEstado());
  }

  @Test
  void alVencerSeBorranSusPropuestas() {
    Donacion donacion = donacionEn(EstadoDonacion.EN_DEPOSITO);

    administracion.aplicar(
        new Transicion(donacion, EstadoDonacion.VENCIDA, null, null), evento -> {});

    assertEquals(List.of(donacion), propuestasBorradas);
  }

  @Test
  void unaFallaSinJustificacionNoCambiaElEstado() {
    Donacion donacion = donacionEn(EstadoDonacion.EN_TRASLADO);

    assertThrows(
        IllegalArgumentException.class,
        () ->
            administracion.aplicar(
                new Transicion(donacion, EstadoDonacion.ENTREGA_FALLIDA, null, " "), evento -> {}));
    assertTrue(donacion.estaEnTraslado());
  }

  private static Donacion donacionEn(EstadoDonacion estado) {
    Donacion donacion =
        new Donacion(
            new PersonaHumana(
                MedioDeContacto.correo("test@test.com"),
                "Juan",
                "Perez",
                "12345678",
                TipoDocumento.DNI,
                Genero.MASCULINO,
                "Calle Falsa 123"),
            List.of(
                new Bien(
                    "Arroz",
                    "",
                    1.0,
                    UnidadMedida.KILOGRAMOS,
                    null,
                    EstadoUso.NO_APLICA,
                    new SubCategoria("Arroz", Categoria.ALIMENTO))));
    donacion.setEntidadBeneficiaria(nuevaEntidad("Comedor"));
    donacion.cambiarEstado(estado, null);
    return donacion;
  }

  private final class PropuestasQueAnotan implements PropuestaRepository {
    @Override
    public Optional<PropuestaDeAsignacion> findPendingByDonacion(Donacion donacion) {
      return Optional.empty();
    }

    @Override
    public List<PropuestaDeAsignacion> findAllPending() {
      return List.of();
    }

    @Override
    public void save(PropuestaDeAsignacion propuesta) {}

    @Override
    public void remove(Donacion donacion) {
      propuestasBorradas.add(donacion);
    }
  }
}
