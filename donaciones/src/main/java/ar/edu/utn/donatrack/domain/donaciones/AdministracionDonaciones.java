package ar.edu.utn.donatrack.domain.donaciones;

import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDeEventos;
import ar.edu.utn.donatrack.domain.notificaciones.PublicadorDiferido;
import ar.edu.utn.donatrack.domain.notificaciones.ServicioNotificaciones;
import ar.edu.utn.donatrack.domain.propuestas.PropuestaRepository;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Los casos de uso de la administración sobre una donación ya cargada: cambiarle el estado y
 * eliminarla. Los comparten la API ({@code PATCH /api/v1/donaciones/{id}/estado}) y la vista
 * ({@code POST /donaciones/{id}/estado}), así las dos aplican las mismas reglas.
 *
 * <p>El cambio de estado corre en una transacción y los avisos que publica el dominio se envían
 * recién después de confirmarla: si algo falla, no se avisa nada de lo que no quedó guardado.
 */
public final class AdministracionDonaciones implements WithSimplePersistenceUnit {
  /**
   * Los estados a los que la administración puede llevar una donación desde cada estado. Es el
   * mismo grafo que implementa {@link EstadoDonacion}, sin la asignación, que se hace por el
   * matchmaking y no por cambio de estado; {@code AdministracionDonacionesTest} verifica que
   * coincidan.
   */
  private static final Map<EstadoDonacion, List<EstadoDonacion>> DESTINOS =
      new EnumMap<>(
          Map.of(
              EstadoDonacion.EN_DEPOSITO, List.of(EstadoDonacion.VENCIDA),
              EstadoDonacion.ASIGNACION_REALIZADA, List.of(EstadoDonacion.LISTA_PARA_ENTREGAR),
              EstadoDonacion.LISTA_PARA_ENTREGAR, List.of(EstadoDonacion.EN_TRASLADO),
              EstadoDonacion.EN_TRASLADO,
                  List.of(EstadoDonacion.ENTREGADA, EstadoDonacion.ENTREGA_FALLIDA),
              EstadoDonacion.ENTREGA_FALLIDA,
                  List.of(EstadoDonacion.VENCIDA, EstadoDonacion.EN_DEPOSITO)));

  private final DonacionesRepository donaciones;
  private final PropuestaRepository propuestas;
  private final ServicioNotificaciones notificaciones;

  public AdministracionDonaciones(
      DonacionesRepository donaciones,
      PropuestaRepository propuestas,
      ServicioNotificaciones notificaciones) {
    this.donaciones = Objects.requireNonNull(donaciones);
    this.propuestas = Objects.requireNonNull(propuestas);
    this.notificaciones = Objects.requireNonNull(notificaciones);
  }

  /**
   * Un cambio de estado pedido.
   *
   * @param donacion donación a transicionar
   * @param destino estado al que pasa
   * @param idCamion patente del camión; la exige el pase a {@link EstadoDonacion#EN_TRASLADO}
   * @param justificacion motivo; lo exige el pase a {@link EstadoDonacion#ENTREGA_FALLIDA}
   */
  public record Transicion(
      Donacion donacion, EstadoDonacion destino, String idCamion, String justificacion) {}

  /** El destino pedido no se alcanza por cambio de estado (por ejemplo, la asignación). */
  public static final class EstadoNoPermitido extends IllegalArgumentException {
    EstadoNoPermitido() {
      super("Estado no permitido.");
    }
  }

  /**
   * Los estados a los que la administración puede llevar una donación que está en {@code actual},
   * en el orden en que se ofrecen.
   */
  public static List<EstadoDonacion> destinosPosibles(EstadoDonacion actual) {
    return DESTINOS.getOrDefault(actual, List.of());
  }

  /** Aplica un cambio de estado; ver {@link #transicionar(List)}. */
  public void transicionar(Transicion transicion) {
    transicionar(List.of(transicion));
  }

  /**
   * Aplica los cambios en una sola transacción: o quedan todos o ninguno. Los avisos se envían
   * después de confirmarla.
   *
   * @throws EstadoNoPermitido si algún destino no se alcanza por cambio de estado
   * @throws IllegalArgumentException si falta el camión o la justificación que pide el destino
   * @throws IllegalStateException si el estado actual no admite la transición
   */
  public void transicionar(List<Transicion> transiciones) {
    PublicadorDiferido publicador = notificaciones.publicadorDiferido();
    withTransaction(
        () -> {
          for (Transicion transicion : transiciones) {
            aplicar(transicion, publicador);
            donaciones.save(transicion.donacion());
          }
        });
    publicador.enviarPendientes();
  }

  /**
   * Agrega a la donación las fotos ya guardadas.
   *
   * @param urls las URLs públicas de las fotos
   */
  public void agregarFotos(Donacion donacion, List<String> urls) {
    withTransaction(
        () -> {
          urls.forEach(donacion::agregarFoto);
          donaciones.save(donacion);
        });
  }

  /**
   * Elimina la donación y sus propuestas pendientes.
   *
   * @throws IllegalStateException si la donación ya no está en depósito
   */
  public void eliminar(Donacion donacion) {
    if (!donacion.esModificable()) {
      throw new IllegalStateException("Sólo se puede eliminar una donación en depósito.");
    }
    withTransaction(
        () -> {
          propuestas.remove(donacion);
          donaciones.deleteById(donacion.getId());
        });
  }

  /** La transición en memoria, sin transacción; los avisos van al publicador recibido. */
  void aplicar(Transicion transicion, PublicadorDeEventos publicador) {
    Donacion donacion = transicion.donacion();
    switch (transicion.destino()) {
      case LISTA_PARA_ENTREGAR -> donacion.planificarRuta();
      case EN_TRASLADO -> donacion.iniciarTraslado(transicion.idCamion(), publicador);
      case ENTREGADA -> donacion.confirmarEntrega(publicador);
      case ENTREGA_FALLIDA -> donacion.reportarFalla(transicion.justificacion(), publicador);
      case VENCIDA -> {
        donacion.marcarVencida();
        propuestas.remove(donacion);
      }
      case EN_DEPOSITO -> donacion.retornarAlDeposito();
      default -> throw new EstadoNoPermitido();
    }
  }
}
