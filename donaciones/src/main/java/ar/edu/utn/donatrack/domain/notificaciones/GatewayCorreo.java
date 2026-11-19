package ar.edu.utn.donatrack.domain.notificaciones;

public interface GatewayCorreo {
  ResultadoEnvio enviar(String destinatario, String asunto, String mensaje);
}
