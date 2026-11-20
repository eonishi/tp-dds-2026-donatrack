package ar.edu.utn.donatrack.web.soporte;

import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.seguimiento.LogisticaNoDisponibleException;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionCamion;
import ar.edu.utn.donatrack.domain.ubicacion.Coordenadas;
import ar.edu.utn.donatrack.domain.seguimiento.PosicionesCamiones;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Arma lo que muestran los mapas de seguimiento: cada donación en camino con su camión (última
 * posición y hora) y el destino. Un camión que lleva varias donaciones se consulta una sola vez.
 */
public final class Seguimiento {
  private final PosicionesCamiones posiciones;

  public Seguimiento(PosicionesCamiones posiciones) {
    this.posiciones = posiciones;
  }

  /** Lo que recibe el mapa por JSON. Solo datos para mostrar: nada de la persona donante. */
  public record Entrega(
      String donacion,
      List<String> bienes,
      String entidad,
      Double destinoLatitud,
      Double destinoLongitud,
      String camion,
      Double latitud,
      Double longitud,
      String actualizadaEn,
      String aviso) {}

  public List<Entrega> entregas(List<Donacion> donaciones) {
    Map<String, Optional<PosicionCamion>> porCamion = new HashMap<>();
    Map<String, String> fallas = new LinkedHashMap<>();
    return donaciones.stream()
        .filter(Donacion::estaEnTraslado)
        .map(
            d -> {
              String patente = d.getIdCamion().orElse(null);
              Optional<PosicionCamion> posicion = Optional.empty();
              String aviso = null;
              if (patente == null) {
                aviso = "Todavía no tiene un camión asignado.";
              } else {
                if (!porCamion.containsKey(patente) && !fallas.containsKey(patente)) {
                  try {
                    porCamion.put(patente, posiciones.ultimaPosicion(patente));
                  } catch (LogisticaNoDisponibleException e) {
                    fallas.put(patente, "No pudimos consultar la ubicación del camión.");
                  }
                }
                aviso = fallas.get(patente);
                posicion = porCamion.getOrDefault(patente, Optional.empty());
                if (aviso == null && posicion.isEmpty()) {
                  aviso = "El camión todavía no informó su ubicación.";
                }
              }
              EntidadBeneficiaria entidad = d.getEntidadBeneficiaria();
              Optional<Coordenadas> destino =
                  entidad == null ? Optional.empty() : entidad.getCoordenadas();
              return new Entrega(
                  d.getId().toString(),
                  Formato.bienes(d),
                  entidad == null ? "" : entidad.getRazonSocial(),
                  destino.map(Coordenadas::latitud).orElse(null),
                  destino.map(Coordenadas::longitud).orElse(null),
                  patente,
                  posicion.map(p -> p.coordenadas().latitud()).orElse(null),
                  posicion.map(p -> p.coordenadas().longitud()).orElse(null),
                  posicion.map(PosicionCamion::actualizadaEn).map(Seguimiento::hora).orElse(null),
                  aviso);
            })
        .toList();
  }

  /** "2026-09-11T11:59:00" → "11/09/2026 11:59". */
  private static String hora(String iso) {
    if (iso == null || iso.length() < 16) {
      return iso;
    }
    return iso.substring(8, 10)
        + "/"
        + iso.substring(5, 7)
        + "/"
        + iso.substring(0, 4)
        + " "
        + iso.substring(11, 16);
  }
}
