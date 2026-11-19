package ar.edu.utn.donatrack.web.necesidades;

import ar.edu.utn.donatrack.domain.beneficiarios.BeneficiariosRepository;
import ar.edu.utn.donatrack.domain.beneficiarios.EntidadBeneficiaria;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.ForbiddenResponse;
import io.javalin.http.NotFoundResponse;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * De qué entidad son las necesidades que ve y carga la persona con sesión en {@code /necesidades}.
 * La entidad opera siempre sobre la suya; la administración elige cuál con {@code ?entidad={id}} (o
 * el campo {@code entidadId} de los formularios). El rol sale de la sesión, no de la URL.
 */
public interface AlcanceNecesidades {
  /**
   * La entidad sobre la que opera.
   *
   * @param pedida el id que llegó en el pedido; la entidad lo ignora
   * @return vacío si la administración todavía no eligió entidad
   * @throws NotFoundResponse si la administración pide una entidad que no existe
   */
  Optional<EntidadBeneficiaria> entidad(String pedida);

  /** Si elige la entidad en un select (y la manda en los formularios). */
  boolean eligeEntidad();

  /** Las opciones del select de entidades; sin select, ninguna. */
  List<Vistas.Opcion> entidades(EntidadBeneficiaria elegida);

  /** A dónde volver después de una acción, con el aviso {@code ok}. */
  String destino(EntidadBeneficiaria entidad, String ok);

  /** Arma el alcance de cada rol. Un rol sin acceso a las necesidades recibe 403. */
  final class PorRol {
    private final BeneficiariosRepository entidades;

    public PorRol(BeneficiariosRepository entidades) {
      this.entidades = entidades;
    }

    AlcanceNecesidades de(Usuario usuario) {
      if (usuario.hasRole(Role.BENEFICIARIO)) {
        return new DeEntidad(usuario);
      }
      if (usuario.hasRole(Role.ADMIN)) {
        return new DeAdministracion();
      }
      throw new ForbiddenResponse("Esta sección es para entidades y la administración.");
    }

    /** La entidad de la sesión: solo la suya, aunque el pedido traiga otro id. */
    private final class DeEntidad implements AlcanceNecesidades {
      private final Usuario usuario;

      DeEntidad(Usuario usuario) {
        this.usuario = usuario;
      }

      @Override
      public Optional<EntidadBeneficiaria> entidad(String pedida) {
        // Una cuenta sin entidad vinculada no puede cargar necesidades.
        return Optional.of(
            usuario
                .getEntidadId()
                .flatMap(entidades::findById)
                .orElseThrow(
                    () -> new ForbiddenResponse("La cuenta no tiene una entidad vinculada.")));
      }

      @Override
      public boolean eligeEntidad() {
        return false;
      }

      @Override
      public List<Vistas.Opcion> entidades(EntidadBeneficiaria elegida) {
        return List.of();
      }

      @Override
      public String destino(EntidadBeneficiaria entidad, String ok) {
        return "/necesidades?ok=" + ok;
      }
    }

    /** La administración: cualquier entidad, elegida en un select armado en el servidor. */
    private final class DeAdministracion implements AlcanceNecesidades {
      @Override
      public Optional<EntidadBeneficiaria> entidad(String pedida) {
        if (pedida == null || pedida.isBlank()) {
          return Optional.empty();
        }
        try {
          return Optional.of(
              entidades.findById(Long.valueOf(pedida.trim())).orElseThrow(NotFoundResponse::new));
        } catch (NumberFormatException e) {
          throw new NotFoundResponse();
        }
      }

      @Override
      public boolean eligeEntidad() {
        return true;
      }

      @Override
      public List<Vistas.Opcion> entidades(EntidadBeneficiaria elegida) {
        Long elegidaId = elegida == null ? null : elegida.getId();
        return entidades.getBeneficiarios().stream()
            .sorted(
                Comparator.comparing(
                    EntidadBeneficiaria::getRazonSocial, String.CASE_INSENSITIVE_ORDER))
            .map(
                e ->
                    Vistas.opcion(
                        String.valueOf(e.getId()),
                        e.getRazonSocial(),
                        Objects.equals(e.getId(), elegidaId)))
            .toList();
      }

      @Override
      public String destino(EntidadBeneficiaria entidad, String ok) {
        return "/necesidades?entidad=" + entidad.getId() + "&ok=" + ok;
      }
    }
  }
}
