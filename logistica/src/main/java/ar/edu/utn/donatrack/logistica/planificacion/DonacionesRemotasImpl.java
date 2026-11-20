package ar.edu.utn.donatrack.logistica.planificacion;

import ar.edu.utn.donatrack.logistica.monitoreo.Coordenadas;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Adaptador REST del puerto {@link DonacionesRemotas} contra el microservicio de donaciones.
 *
 * <p>La lista sale de {@code GET /api/v1/donaciones?estado=ASIGNACION_REALIZADA} ({@code
 * DonacionResponse} tal cual: se leen {@code id} y {@code entidadBeneficiariaId} y se ignora el
 * resto). La ubicación de cada entidad sale de {@code GET /api/v1/beneficiarias/{id}/ubicacion},
 * una vez por entidad distinta.
 */
public class DonacionesRemotasImpl implements DonacionesRemotas {

  private static final Logger LOGGER = LoggerFactory.getLogger(DonacionesRemotasImpl.class);

  private final String apiUrl;
  private final String apiKey;
  private final HttpClient httpClient;
  private final ObjectMapper objectMapper;

  public DonacionesRemotasImpl(
      String apiUrl, String apiKey, HttpClient httpClient, ObjectMapper objectMapper) {
    this.apiUrl = apiUrl;
    this.apiKey = apiKey;
    this.httpClient = httpClient;
    this.objectMapper = objectMapper;
  }

  /** Ítem de {@code DonacionResponse}: solo los campos que usa logística. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record DonacionResponseDto(UUID id, Long entidadBeneficiariaId) {}

  /** Coordenadas con los nombres que usa donaciones. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record CoordenadasDto(Double latitud, Double longitud) {}

  /** Respuesta de {@code GET /api/v1/beneficiarias/{id}/ubicacion}. */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record UbicacionEntidadDto(Long id, String direccion, CoordenadasDto coordenadas) {}

  @Override
  public List<DonacionAsignada> listarEnAsignacionRealizada() {
    HttpRequest request =
        HttpRequest.newBuilder()
            .uri(URI.create(apiUrl + "/api/v1/donaciones?estado=ASIGNACION_REALIZADA"))
            .header("Authorization", apiKey)
            .header("Accept", "application/json")
            .GET()
            .build();

    try {
      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());
      validarRespuesta(response);

      List<DonacionResponseDto> donaciones =
          objectMapper.readValue(response.body(), new TypeReference<>() {});

      List<DonacionAsignada> asignadas = new ArrayList<>();
      for (DonacionResponseDto dto : donaciones) {
        if (dto.entidadBeneficiariaId() == null) {
          LOGGER.warn(
              "Donación {} en ASIGNACION_REALIZADA sin entidad beneficiaria: no se planifica",
              dto.id());
          continue;
        }
        asignadas.add(new DonacionAsignada(dto.id(), dto.entidadBeneficiariaId()));
      }
      return asignadas;
    } catch (IOException | InterruptedException e) {
      if (e instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      throw new RuntimeException("Error en la comunicación con servicio donaciones", e);
    }
  }

  @Override
  public List<DonacionPlanificable> ubicar(List<DonacionAsignada> donaciones) {
    // Una sola consulta por entidad, aunque tenga varias donaciones.
    Map<Long, UbicacionEntidadDto> ubicaciones = new HashMap<>();
    for (DonacionAsignada donacion : donaciones) {
      ubicaciones.computeIfAbsent(donacion.idEntidadBeneficiaria(), this::consultarUbicacion);
    }

    List<DonacionPlanificable> planificables = new ArrayList<>();
    for (DonacionAsignada donacion : donaciones) {
      UbicacionEntidadDto ubicacion = ubicaciones.get(donacion.idEntidadBeneficiaria());
      if (!estaUbicada(ubicacion)) {
        LOGGER.warn(
            "Donación {} salteada: la entidad beneficiaria {} no tiene dirección o coordenadas;"
                + " queda en ASIGNACION_REALIZADA para la próxima planificación",
            donacion.idDonacion(),
            donacion.idEntidadBeneficiaria());
        continue;
      }
      planificables.add(
          new DonacionPlanificable(
              donacion.idDonacion(),
              donacion.idEntidadBeneficiaria(),
              ubicacion.direccion(),
              new Coordenadas(
                  ubicacion.coordenadas().latitud(), ubicacion.coordenadas().longitud())));
    }
    return planificables;
  }

  private static boolean estaUbicada(UbicacionEntidadDto ubicacion) {
    return ubicacion.direccion() != null
        && !ubicacion.direccion().isBlank()
        && ubicacion.coordenadas() != null
        && ubicacion.coordenadas().latitud() != null
        && ubicacion.coordenadas().longitud() != null;
  }

  private UbicacionEntidadDto consultarUbicacion(Long idEntidad) {
    HttpRequest request =
        HttpRequest.newBuilder()
            .uri(URI.create(apiUrl + "/api/v1/beneficiarias/" + idEntidad + "/ubicacion"))
            .header("Authorization", apiKey)
            .header("Accept", "application/json")
            .GET()
            .build();

    String error = "Error al consultar la ubicación de la entidad beneficiaria " + idEntidad;
    try {
      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());
      try {
        validarRespuesta(response);
      } catch (RuntimeException e) {
        throw new RuntimeException(error + ": " + e.getMessage(), e);
      }
      UbicacionEntidadDto ubicacion =
          objectMapper.readValue(response.body(), UbicacionEntidadDto.class);
      if (ubicacion == null) {
        throw new RuntimeException(error + ": respuesta vacía");
      }
      return ubicacion;
    } catch (IOException | InterruptedException e) {
      if (e instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      throw new RuntimeException(error, e);
    }
  }

  @Override
  public void notificarListaParaEntregar(List<UUID> donaciones) {
    actualizarMasivo(donaciones, "LISTA_PARA_ENTREGAR", null);
  }

  @Override
  public void notificarInicioTraslado(List<UUID> donaciones, String idCamion) {
    actualizarMasivo(donaciones, "EN_TRASLADO", idCamion);
  }

  private void actualizarMasivo(List<UUID> donaciones, String estado, String idCamion) {
    if (donaciones.isEmpty()) {
      return;
    }

    List<Map<String, Object>> payload =
        donaciones.stream()
            .map(
                d -> {
                  if (idCamion != null) {
                    return Map.of(
                        "idDonacion",
                        (Object) d.toString(),
                        "estado",
                        (Object) estado,
                        "idCamion",
                        (Object) idCamion);
                  }
                  return Map.of(
                      "idDonacion", (Object) d.toString(), "estado", (Object) estado);
                })
            .toList();

    try {
      HttpRequest request =
          HttpRequest.newBuilder()
              .uri(URI.create(apiUrl + "/api/v1/donaciones/estado"))
              .header("Authorization", apiKey)
              .header("Content-Type", "application/json")
              .method(
                  "PATCH",
                  HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
              .build();

      HttpResponse<String> response =
          httpClient.send(request, HttpResponse.BodyHandlers.ofString());
      validarRespuesta(response);
    } catch (IOException | InterruptedException e) {
      if (e instanceof InterruptedException) {
        Thread.currentThread().interrupt();
      }
      throw new RuntimeException("Error al comunicarse con el servicio de donaciones", e);
    }
  }

  private void validarRespuesta(HttpResponse<String> response) {
    if (response.statusCode() >= 400) {
      try {
        JsonNode problem = objectMapper.readTree(response.body());
        String detail = problem.has("detail") ? problem.get("detail").asText() : response.body();
        throw new RuntimeException("Error HTTP " + response.statusCode() + ": " + detail);
      } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
        throw new RuntimeException("Error HTTP " + response.statusCode() + ": " + response.body());
      }
    }
  }
}
