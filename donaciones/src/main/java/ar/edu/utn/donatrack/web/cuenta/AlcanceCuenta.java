package ar.edu.utn.donatrack.web.cuenta;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.domain.notificaciones.AvisoBandeja;
import ar.edu.utn.donatrack.domain.notificaciones.BandejaNotificacionesRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import io.javalin.http.ForbiddenResponse;
import java.util.List;

/**
 * Qué parte de un recurso compartido le corresponde a la persona con sesión. Las rutas son por
 * recurso ({@code /notificaciones}, {@code /seguimiento}): el rol no está en la URL, sale de la
 * sesión y elige el alcance. Así el handler no se llena de {@code if (rol)}.
 */
public interface AlcanceCuenta {
  /** Las donaciones que le tocan: las que donó o las que tiene asignadas su entidad. */
  List<Donacion> donaciones();

  /** Su bandeja de avisos. */
  List<AvisoBandeja> avisos();

  /** Si mira como entidad beneficiaria (cambia los textos de la vista). */
  boolean esEntidad();

  /** Arma el alcance de cada rol. Un rol sin alcance para estos recursos recibe 403. */
  final class PorRol {
    private final DonacionesRepository donaciones;
    private final BandejaNotificacionesRepository bandeja;

    public PorRol(DonacionesRepository donaciones, BandejaNotificacionesRepository bandeja) {
      this.donaciones = donaciones;
      this.bandeja = bandeja;
    }

    AlcanceCuenta de(Usuario usuario) {
      if (usuario.hasRole(Role.DONANTE)) {
        return new DeDonante(usuario);
      }
      if (usuario.hasRole(Role.BENEFICIARIO)) {
        return new DeEntidad(usuario);
      }
      throw new ForbiddenResponse("Esta sección es para personas donantes y entidades.");
    }

    private final class DeDonante implements AlcanceCuenta {
      private final Usuario usuario;

      DeDonante(Usuario usuario) {
        this.usuario = usuario;
      }

      @Override
      public List<Donacion> donaciones() {
        return usuario.getDonanteId().map(donaciones::getDonacionesDeDonante).orElse(List.of());
      }

      @Override
      public List<AvisoBandeja> avisos() {
        return usuario.getDonanteId().map(bandeja::deDonante).orElse(List.of());
      }

      @Override
      public boolean esEntidad() {
        return false;
      }
    }

    private final class DeEntidad implements AlcanceCuenta {
      private final Usuario usuario;

      DeEntidad(Usuario usuario) {
        this.usuario = usuario;
      }

      @Override
      public List<Donacion> donaciones() {
        return usuario.getEntidadId().map(donaciones::getDonacionesDeEntidad).orElse(List.of());
      }

      @Override
      public List<AvisoBandeja> avisos() {
        return usuario.getEntidadId().map(bandeja::deEntidad).orElse(List.of());
      }

      @Override
      public boolean esEntidad() {
        return true;
      }
    }
  }
}
