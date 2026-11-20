package ar.edu.utn.donatrack.api.dto;

import ar.edu.utn.donatrack.domain.ubicacion.Coordenadas;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;

public final class EntidadDtos {
  private EntidadDtos() {}

  public record EntidadRequest(
      @NotBlank String razonSocial,
      @NotBlank String direccion,
      @NotBlank String telefono,
      List<@Email String> correos) {}

  public record EntidadResponse(
      long id,
      String razonSocial,
      String direccion,
      String telefono,
      List<String> correos,
      List<UUID> necesidades) {}

  /**
   * Vista reducida de la entidad para logística: dónde se entrega y en qué coordenadas.
   *
   * @param id identificador de la entidad
   * @param direccion dirección de entrega (puede faltar)
   * @param coordenadas coordenadas de la dirección, o {@code null} si todavía no se ubicó
   */
  public record UbicacionEntidadResponse(long id, String direccion, Coordenadas coordenadas) {}
}
