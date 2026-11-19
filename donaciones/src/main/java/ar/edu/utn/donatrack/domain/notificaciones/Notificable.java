package ar.edu.utn.donatrack.domain.notificaciones;

/** Destinatario de notificaciones: sabe por qué medios de contacto notificarse. */
public interface Notificable {
  /**
   * Envía el mensaje por los medios de contacto que este destinatario elige.
   *
   * @param mensaje texto a enviar
   * @param canales gateways disponibles para enviar
   */
  void notificar(String mensaje, NotificadorPorCanal canales);
}
