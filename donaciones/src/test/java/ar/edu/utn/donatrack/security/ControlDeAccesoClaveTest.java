package ar.edu.utn.donatrack.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ControlDeAccesoClaveTest {

  @Test
  void conClaveConfiguradaSoloAceptaLaMisma() {
    assertTrue(ControlDeAcceso.claveValida("k", "k"));
    assertFalse(ControlDeAcceso.claveValida("otra", "k"));
  }

  @Test
  void sinClaveConfiguradaSeRechazaCualquierClave() {
    assertFalse(ControlDeAcceso.claveValida("k", ""));
    assertFalse(ControlDeAcceso.claveValida("S2S_SECRET_KEY", ""));
    assertFalse(ControlDeAcceso.claveValida("", ""));
  }

  @Test
  void unaClaveRecibidaVaciaSeRechaza() {
    assertFalse(ControlDeAcceso.claveValida("", "k"));
    assertFalse(ControlDeAcceso.claveValida(null, "k"));
  }
}
