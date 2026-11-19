package ar.edu.utn.donatrack.domain.bienes;

public enum Categoria {
  ALIMENTO,
  MOBILIARIO,
  VESTIMENTA;

  public boolean requiereEstadoDeUso() {
    return this == MOBILIARIO || this == VESTIMENTA;
  }
}
