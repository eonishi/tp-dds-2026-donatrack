package ar.edu.utn.donatrack.domain.notificaciones.eventos;

import ar.edu.utn.donatrack.domain.donantes.Donante;
import ar.edu.utn.donatrack.domain.notificaciones.Notificacion;
import java.util.List;
import java.util.Objects;

public class EventoAusenciaDonante implements EventoNotificable {
  private final Donante donante;

  public EventoAusenciaDonante(Donante donante) {
    this.donante = Objects.requireNonNull(donante);
  }

  @Override
  public List<Notificacion> generarNotificaciones() {
    return List.of(
        new Notificacion(
            donante,
            "Hace más de 20 días que no recibimos una donación tuya. "
                + "¿Te animas a colaborar nuevamente?"));
  }
}
