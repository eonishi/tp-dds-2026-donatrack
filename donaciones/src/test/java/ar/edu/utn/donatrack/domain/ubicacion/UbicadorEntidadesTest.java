package ar.edu.utn.donatrack.domain.ubicacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.Javalin;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class UbicadorEntidadesTest implements WithSimplePersistenceUnit {

  // Solo las entidades de este test: la base es compartida y otros tests dejan necesidades que
  // referencian a las suyas.
  private final List<Long> creadas = new ArrayList<>();

  @AfterEach
  void limpiar() {
    withTransaction(
        () ->
            creadas.stream()
                .map(id -> find(EntidadBeneficiaria.class, id))
                .filter(entidad -> entidad != null)
                .forEach(this::remove));
  }

  @Test
  void ubicaLasEntidadesPendientesYNoReintentaLasQueNoEncuentra() {
    Long encontrada = guardar("Comedor", "Av. Medrano 951, CABA");
    Long perdida = guardar("Merendero", "Calle que no existe 0");
    List<String> consultadas = new ArrayList<>();
    Geocodificador geocodificador =
        direccion -> {
          consultadas.add(direccion);
          return direccion.startsWith("Av. Medrano")
              ? Optional.of(new Coordenadas(-34.598, -58.420))
              : Optional.empty();
        };
    UbicadorEntidades ubicador =
        new UbicadorEntidades(new BeneficiariosRepository(), geocodificador, 0);

    ubicador.ubicarPendientes();
    ubicador.ubicarPendientes();

    assertEquals(2, consultadas.size(), "la segunda pasada no repite");
    entityManager().clear();
    assertEquals(
        Optional.of(new Coordenadas(-34.598, -58.420)),
        find(EntidadBeneficiaria.class, encontrada).getCoordenadas());
    assertFalse(find(EntidadBeneficiaria.class, perdida).estaUbicada());
    assertEquals(Optional.empty(), find(EntidadBeneficiaria.class, perdida).getCoordenadas());
    assertFalse(find(EntidadBeneficiaria.class, perdida).faltaUbicar());
  }

  @Test
  void unaPasadaUbicaTodasLasEntidadesPendientes() {
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < 31; i++) {
      ids.add(guardar("Comedor " + i, "Av. Medrano " + i + ", CABA"));
    }

    new UbicadorEntidades(
            new BeneficiariosRepository(),
            direccion -> Optional.of(new Coordenadas(-34.598, -58.420)),
            0)
        .ubicarPendientes();

    entityManager().clear();
    assertTrue(ids.stream().allMatch(id -> find(EntidadBeneficiaria.class, id).estaUbicada()));
  }

  @Test
  void lasCoordenadasSeGuardanEnLasColumnasLatitudYLongitud() {
    // Si se renombraran los campos del embeddable, hbm2ddl=update crearía columnas nuevas vacías y
    // todas las entidades volverían a geocodificarse: las columnas existentes no pueden cambiar.
    Long ubicada = guardar("Comedor", "Av. Medrano 951, CABA");
    Long perdida = guardar("Merendero", "Calle que no existe 0");
    new UbicadorEntidades(
            new BeneficiariosRepository(),
            direccion ->
                direccion.startsWith("Av. Medrano")
                    ? Optional.of(new Coordenadas(-34.598, -58.420))
                    : Optional.empty(),
            0)
        .ubicarPendientes();

    assertEquals(List.of(-34.598, -58.420, true), columnas(ubicada));
    assertEquals(Arrays.asList(null, null, true), columnas(perdida));
  }

  @Test
  void ubicarExigeCoordenadas() {
    EntidadBeneficiaria entidad = new EntidadBeneficiaria("Comedor", "Calle 1", "11");

    assertThrows(NullPointerException.class, () -> entidad.ubicar(null));
    assertFalse(entidad.estaUbicada());
    assertTrue(entidad.faltaUbicar());
  }

  @Test
  void siElServicioNoRespondeSeReintentaEnLaProximaPasada() {
    Long id = guardar("Comedor", "Av. Medrano 951, CABA");
    new UbicadorEntidades(
            new BeneficiariosRepository(),
            direccion -> {
              throw new GeocodificacionNoDisponibleException("caído", null);
            },
            0)
        .ubicarPendientes();

    entityManager().clear();
    assertTrue(find(EntidadBeneficiaria.class, id).faltaUbicar());
  }

  @Test
  void cambiarLaDireccionObligaAUbicarDeNuevo() {
    EntidadBeneficiaria entidad = new EntidadBeneficiaria("Comedor", "Calle 1", "11");
    entidad.ubicar(new Coordenadas(-34.6, -58.4));

    entidad.actualizarDatos("Comedor", "Calle 2", "11", List.of());

    assertTrue(entidad.faltaUbicar());
    assertFalse(entidad.estaUbicada());
    assertEquals(Optional.empty(), entidad.getCoordenadas());
  }

  @Test
  void conservarLaDireccionConservaLaUbicacion() {
    EntidadBeneficiaria entidad = new EntidadBeneficiaria("Comedor", "Calle 1", "11");
    entidad.ubicar(new Coordenadas(-34.6, -58.4));

    entidad.actualizarDatos("Comedor nuevo", "Calle 1", "22", List.of());

    assertFalse(entidad.faltaUbicar());
    assertEquals(Optional.of(new Coordenadas(-34.6, -58.4)), entidad.getCoordenadas());
  }

  @Test
  void nominatimSeConsultaPorArgentinaYDevuelveLaPrimeraCoincidencia() {
    List<String> pedidos = new ArrayList<>();
    Javalin nominatim =
        Javalin.create()
            .get(
                "/search",
                ctx -> {
                  pedidos.add(ctx.queryParam("q") + "|" + ctx.queryParam("countrycodes"));
                  pedidos.add(ctx.header("User-Agent"));
                  ctx.contentType("application/json")
                      .result(
                          switch (ctx.queryParam("q")) {
                            case "Medrano" -> "[{\"lat\":\"-34.598\",\"lon\":\"-58.420\"}]";
                            case "SinLat" -> "[{\"lon\":\"-58.420\"}]";
                            case "SinLon" -> "[{\"lat\":\"-34.598\"}]";
                            case "Ilegible" -> "[{\"lat\":\"norte\",\"lon\":\"-58.420\"}]";
                            default -> "[]";
                          });
                })
            .start(0);
    try {
      Geocodificador geocodificador =
          new GeocodificadorNominatim(
              HttpClient.newHttpClient(), "http://localhost:" + nominatim.port());

      assertEquals(
          Optional.of(new Coordenadas(-34.598, -58.420)), geocodificador.ubicar("Medrano"));
      assertEquals(Optional.empty(), geocodificador.ubicar("Nada"));
      assertEquals("Medrano|ar", pedidos.get(0));
      // Un campo faltante o ilegible no puede convertirse en el punto (0, 0).
      assertEquals(Optional.empty(), geocodificador.ubicar("SinLat"));
      assertEquals(Optional.empty(), geocodificador.ubicar("SinLon"));
      assertEquals(Optional.empty(), geocodificador.ubicar("Ilegible"));
      assertTrue(pedidos.get(1).startsWith("DonaTrack/"), "Nominatim exige identificarse");
    } finally {
      nominatim.stop();
    }
  }

  @Test
  void unErrorDeNominatimNoSeConfundeConUnaDireccionInexistente() {
    Javalin caido = Javalin.create().get("/search", ctx -> ctx.status(503)).start(0);
    try {
      Geocodificador geocodificador =
          new GeocodificadorNominatim(
              HttpClient.newHttpClient(), "http://localhost:" + caido.port());
      assertThrows(GeocodificacionNoDisponibleException.class, () -> geocodificador.ubicar("X"));
    } finally {
      caido.stop();
    }
  }

  private List<Object> columnas(Long id) {
    entityManager().clear();
    Object[] fila =
        (Object[])
            entityManager()
                .createNativeQuery(
                    "select latitud, longitud, ubicacionIntentada from EntidadBeneficiaria"
                        + " where id = ?1")
                .setParameter(1, id)
                .getSingleResult();
    return Arrays.asList(fila);
  }

  private Long guardar(String nombre, String direccion) {
    EntidadBeneficiaria entidad = new EntidadBeneficiaria(nombre, direccion, "1111111111");
    withTransaction(() -> persist(entidad));
    creadas.add(entidad.getId());
    return entidad.getId();
  }
}
