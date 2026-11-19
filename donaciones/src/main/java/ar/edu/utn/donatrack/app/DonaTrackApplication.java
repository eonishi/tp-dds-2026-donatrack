package ar.edu.utn.donatrack.app;

import ar.edu.utn.donatrack.demo.DemoDataset;
import ar.edu.utn.donatrack.security.AuthService;
import java.time.Clock;

public final class DonaTrackApplication {
  private DonaTrackApplication() {}

  public static void main(String[] args) {
    int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "7070"));
    ConfiguracionBase.desdeEntorno();
    DemoDataset.instancia().initialize(new AuthService(), Clock.systemDefaultZone());
    DonaTrackServidor.create().start(port);
  }
}
