package ar.edu.utn.donatrack.api.mappers;

import ar.edu.utn.donatrack.api.dto.DonacionDtos.BienResponse;
import ar.edu.utn.donatrack.api.dto.DonacionDtos.DonacionResponse;
import ar.edu.utn.donatrack.api.dto.DonacionDtos.HistorialEstadoResponse;
import ar.edu.utn.donatrack.api.dto.DonanteDtos.DonanteResponse;
import ar.edu.utn.donatrack.api.dto.DonanteDtos.MedioContactoResponse;
import ar.edu.utn.donatrack.api.dto.DonanteDtos.RepresentanteRequest;
import ar.edu.utn.donatrack.api.dto.EntidadDtos.EntidadResponse;
import ar.edu.utn.donatrack.api.dto.EntidadDtos.UbicacionEntidadResponse;
import ar.edu.utn.donatrack.api.dto.MatchmakingDtos.CandidatoResponse;
import ar.edu.utn.donatrack.api.dto.MatchmakingDtos.PropuestaResponse;
import ar.edu.utn.donatrack.api.dto.NecesidadDtos.NecesidadResponse;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.domain.beneficiarios.Necesidad;
import ar.edu.utn.donatrack.domain.beneficiarios.NecesidadRecurrente;
import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.HistorialEstado;
import ar.edu.utn.donatrack.domain.donantes.Donante;
import ar.edu.utn.donatrack.domain.donantes.MedioDeContacto;
import ar.edu.utn.donatrack.domain.donantes.PersonaHumana;
import ar.edu.utn.donatrack.domain.donantes.PersonajeJuridica;
import ar.edu.utn.donatrack.domain.donantes.TipoPersona;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaDeAsignacion;
import java.util.List;

public final class ApiMapper {
  private ApiMapper() {}

  public static DonanteResponse donante(Donante donante) {
    PersonaHumana humana = donante instanceof PersonaHumana valor ? valor : null;
    PersonajeJuridica juridica = donante instanceof PersonajeJuridica valor ? valor : null;
    List<MedioContactoResponse> contactos =
        donante.getMediosDeContacto().stream()
            .map(
                medio ->
                    new MedioContactoResponse(
                        DonanteMapper.tipoDeMedio(medio.getCanal()),
                        medio.getContacto(),
                        medio.equals(donante.getMedioContactoPredeterminado())))
            .toList();
    List<RepresentanteRequest> representantes =
        juridica == null
            ? List.of()
            : juridica.getRepresentantes().stream()
                .map(r -> new RepresentanteRequest(r.getNombre(), r.getApellido()))
                .toList();
    return new DonanteResponse(
        donante.getId(),
        humana != null ? TipoPersona.HUMANA : TipoPersona.JURIDICA,
        donante.getNumDocumento(),
        donante.getDocumento(),
        contactos,
        humana == null ? null : humana.getNombre(),
        humana == null ? null : humana.getApellido(),
        humana == null ? null : humana.getEdad(),
        humana == null ? null : humana.getGenero(),
        humana == null ? null : humana.getDireccion(),
        juridica == null ? null : juridica.getRazonSocial(),
        juridica == null ? null : juridica.getTipoOrganizacion(),
        juridica == null ? null : juridica.getRubro(),
        representantes);
  }

  public static EntidadResponse entidad(EntidadBeneficiaria entidad) {
    return new EntidadResponse(
        entidad.getId(),
        entidad.getRazonSocial(),
        entidad.getDireccion(),
        entidad.getTelefono(),
        entidad.getCorreos().stream().map(MedioDeContacto::getContacto).toList(),
        necesidades(entidad).stream().map(NecesidadResponse::id).toList());
  }

  public static UbicacionEntidadResponse ubicacion(EntidadBeneficiaria entidad) {
    return new UbicacionEntidadResponse(
        entidad.getId(), entidad.getDireccion(), entidad.getCoordenadas().orElse(null));
  }

  /**
   * Traduce las necesidades de una entidad al contrato HTTP.
   *
   * <p>Es el único punto que recorre la colección completa de necesidades de la entidad: el resto
   * del sistema consulta la entidad por los mensajes del dominio.
   *
   * @param entidad entidad cuyas necesidades se traducen
   * @return las necesidades de la entidad, extraordinarias y recurrentes
   */
  public static List<NecesidadResponse> necesidades(EntidadBeneficiaria entidad) {
    return entidad.necesidades().stream().map(necesidad -> necesidad(necesidad, entidad)).toList();
  }

  public static NecesidadResponse necesidad(Necesidad necesidad, EntidadBeneficiaria entidad) {
    NecesidadRecurrente recurrente = necesidad instanceof NecesidadRecurrente valor ? valor : null;
    return new NecesidadResponse(
        necesidad.getId(),
        entidad.getId(),
        recurrente == null ? "EXTRAORDINARIA" : "RECURRENTE",
        recurrente == null ? null : recurrente.getPeriodo(),
        necesidad.getDescripcion(),
        necesidad.getCantidadObjetivo(),
        necesidad.getCantidadRecibida(),
        necesidad.estaSatisfecha(),
        necesidad.getUnidad(),
        necesidad.getSubcategoria().getNombre(),
        necesidad.getSubcategoria().getCategoria());
  }

  public static DonacionResponse donacion(Donacion donacion) {
    List<BienResponse> bienes =
        donacion.getBienes().stream()
            .map(
                bien ->
                    new BienResponse(
                        bien.getDescripcion(),
                        bien.getFoto(),
                        bien.getCantidad(),
                        bien.getUnidad(),
                        bien.getFechaVencimiento(),
                        bien.getEstadoDeUso(),
                        bien.getSubcategoria().getNombre(),
                        bien.getSubcategoria().getCategoria()))
            .toList();
    return new DonacionResponse(
        donacion.getId(),
        donacion.getDonante().getId(),
        donacion.getEntidadBeneficiaria() == null
            ? null
            : donacion.getEntidadBeneficiaria().getId(),
        donacion.getEstado(),
        bienes,
        donacion.getFotos());
  }

  public static HistorialEstadoResponse historial(HistorialEstado historial) {
    return new HistorialEstadoResponse(
        historial.getFecha(), historial.getEstadoAlcanzado(), historial.getJustificacion());
  }

  /**
   * Traduce una propuesta de asignación al contrato HTTP.
   *
   * <p>La propuesta expone una sola lista plana de candidatos: la intersección de los algoritmos
   * cuando existe, su unión cuando no.
   *
   * @param propuesta propuesta que se traduce
   * @return la propuesta con su lista de candidatos
   */
  public static PropuestaResponse propuesta(PropuestaDeAsignacion propuesta) {
    List<CandidatoResponse> candidatos =
        propuesta.getCandidatos().stream()
            .map(
                candidato ->
                    new CandidatoResponse(
                        candidato.getEntidadBeneficiaria().getId(),
                        candidato.getEntidadBeneficiaria().getRazonSocial(),
                        candidato.getPuntaje()))
            .toList();
    return new PropuestaResponse(
        propuesta.getDonacion().getId(), propuesta.isPendiente(), candidatos);
  }
}
