package ar.edu.utn.donatrack.web.donaciones;

import ar.edu.utn.donatrack.domain.donaciones.Donacion;
import ar.edu.utn.donatrack.domain.donaciones.DonacionesRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.cuenta.AlcanceCuenta;
import io.javalin.http.ForbiddenResponse;
import io.javalin.http.NotFoundResponse;
import io.javalin.security.RouteRole;
import java.util.List;
import java.util.UUID;

/**
 * Qué donaciones ve la persona con sesión en {@code /donaciones} y {@code /donaciones/{id}}. La
 * donante ve las suyas; la entidad, su historial (las que le asignaron o recibió); la
 * administración, todas. El rol sale de la sesión, no de la URL.
 */
public interface AlcanceDonaciones {
  /**
   * Los roles que entran a las rutas. Se declaran junto a {@link PorRol#de} para que el guard de la
   * ruta y el alcance no se desfasen: un rol nuevo se agrega en los dos lugares a la vez.
   */
  RouteRole[] ROLES = {Role.DONANTE, Role.BENEFICIARIO, Role.ADMIN};

  /** Las donaciones del listado, antes de los filtros. */
  List<Donacion> donaciones();

  /** Si la puede ver. Lo que no ve responde 404, como si no existiera. */
  boolean puedeVer(Donacion donacion);

  /** Si se muestra quién donó (solo la administración). */
  boolean muestraDonante();

  /**
   * Desde qué rol mira: {@code donante}, {@code entidad} o {@code admin}. La vista elige textos con
   * esto y no con los roles de la cuenta, así una cuenta con dos roles ve textos de su alcance.
   */
  String vista();

  /**
   * Si puede cambiar el estado, cargar fotos y eliminar (solo la administración). Decide qué
   * formularios se muestran; las acciones lo vuelven a exigir en el servidor.
   */
  default boolean administra() {
    return false;
  }

  /** Arma el alcance de cada rol. Un rol sin alcance recibe 403. */
  final class PorRol {
    private final DonacionesRepository donaciones;

    public PorRol(DonacionesRepository donaciones) {
      this.donaciones = donaciones;
    }

    /**
     * El alcance de la persona con sesión. Una cuenta con más de un rol toma el primero en este
     * orden: donante, entidad, administración (el mismo orden de {@link AlcanceCuenta.PorRol}).
     */
    AlcanceDonaciones de(Usuario usuario) {
      if (usuario.hasRole(Role.DONANTE)) {
        return new DeDonante(usuario);
      }
      if (usuario.hasRole(Role.BENEFICIARIO)) {
        return new DeEntidad(usuario);
      }
      if (usuario.hasRole(Role.ADMIN)) {
        return new DeAdministracion();
      }
      throw new ForbiddenResponse("Esta sección es para donantes, entidades y la administración.");
    }

    /**
     * La donación pedida, si existe y la puede ver. Un id mal formado, inexistente o ajeno da el
     * mismo 404.
     */
    Donacion visible(AlcanceDonaciones alcance, String id) {
      UUID uuid;
      try {
        uuid = UUID.fromString(id);
      } catch (IllegalArgumentException e) {
        throw new NotFoundResponse("No existe esa donación.");
      }
      return donaciones
          .findById(uuid)
          .filter(alcance::puedeVer)
          .orElseThrow(() -> new NotFoundResponse("No existe esa donación."));
    }

    private final class DeDonante implements AlcanceDonaciones {
      private final Usuario usuario;

      DeDonante(Usuario usuario) {
        this.usuario = usuario;
      }

      @Override
      public List<Donacion> donaciones() {
        return usuario.getDonanteId().map(donaciones::getDonacionesDeDonante).orElse(List.of());
      }

      @Override
      public boolean puedeVer(Donacion donacion) {
        return usuario.getDonanteId().map(donacion::fueDonadaPor).orElse(false);
      }

      @Override
      public boolean muestraDonante() {
        return false;
      }

      @Override
      public String vista() {
        return "donante";
      }
    }

    private final class DeEntidad implements AlcanceDonaciones {
      private final Usuario usuario;

      DeEntidad(Usuario usuario) {
        this.usuario = usuario;
      }

      @Override
      public List<Donacion> donaciones() {
        return usuario.getEntidadId().map(donaciones::getDonacionesDeEntidad).orElse(List.of());
      }

      @Override
      public boolean puedeVer(Donacion donacion) {
        return usuario.getEntidadId().map(donacion::estaAsignadaA).orElse(false);
      }

      @Override
      public boolean muestraDonante() {
        return false;
      }

      @Override
      public String vista() {
        return "entidad";
      }
    }

    private final class DeAdministracion implements AlcanceDonaciones {
      @Override
      public List<Donacion> donaciones() {
        return donaciones.getDonaciones();
      }

      @Override
      public boolean puedeVer(Donacion donacion) {
        return true;
      }

      @Override
      public boolean muestraDonante() {
        return true;
      }

      @Override
      public String vista() {
        return "admin";
      }

      @Override
      public boolean administra() {
        return true;
      }
    }
  }
}
