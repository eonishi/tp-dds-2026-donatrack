package ar.edu.utn.donatrack.domain.ubicacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CoordenadasTest {

  @Test
  void aceptaLosExtremosDelRango() {
    Coordenadas norte = new Coordenadas(90, 180);
    Coordenadas sur = new Coordenadas(-90, -180);

    assertEquals(90, norte.latitud());
    assertEquals(180, norte.longitud());
    assertEquals(-90, sur.latitud());
    assertEquals(-180, sur.longitud());
  }

  @Test
  void conservaLaPrecisionSinRedondear() {
    Coordenadas punto = new Coordenadas(-34.5984572, -58.4200713);

    assertEquals(-34.5984572, punto.latitud());
    assertEquals(-58.4200713, punto.longitud());
  }

  @Test
  void rechazaUnaLatitudFueraDeRango() {
    IllegalArgumentException error =
        assertThrows(IllegalArgumentException.class, () -> new Coordenadas(90.1, 0));
    assertEquals("Latitud fuera de rango [-90, 90]: 90.1", error.getMessage());
    assertThrows(IllegalArgumentException.class, () -> new Coordenadas(-90.1, 0));
  }

  @Test
  void rechazaUnaLongitudFueraDeRango() {
    IllegalArgumentException error =
        assertThrows(IllegalArgumentException.class, () -> new Coordenadas(0, 180.1));
    assertEquals("Longitud fuera de rango [-180, 180]: 180.1", error.getMessage());
    assertThrows(IllegalArgumentException.class, () -> new Coordenadas(0, -180.1));
  }

  @Test
  void rechazaValoresNoFinitos() {
    IllegalArgumentException error =
        assertThrows(IllegalArgumentException.class, () -> new Coordenadas(Double.NaN, 0));
    assertEquals("Coordenadas no finitas: NaN, 0.0", error.getMessage());
    assertThrows(IllegalArgumentException.class, () -> new Coordenadas(0, Double.NaN));
    assertThrows(
        IllegalArgumentException.class, () -> new Coordenadas(Double.POSITIVE_INFINITY, 0));
    assertThrows(
        IllegalArgumentException.class, () -> new Coordenadas(0, Double.NEGATIVE_INFINITY));
  }

  @Test
  void seComparaPorValor() {
    assertEquals(new Coordenadas(-34.6, -58.4), new Coordenadas(-34.6, -58.4));
    assertEquals(
        new Coordenadas(-34.6, -58.4).hashCode(), new Coordenadas(-34.6, -58.4).hashCode());
    assertNotEquals(new Coordenadas(-34.6, -58.4), new Coordenadas(-34.6, -58.5));
  }
}
