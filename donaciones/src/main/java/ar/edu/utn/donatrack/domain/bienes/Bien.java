package ar.edu.utn.donatrack.domain.bienes;

import java.time.LocalDate;
import java.util.Objects;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;

@Entity
public class Bien {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private String descripcion;
  private String foto;
  private double cantidad;

  @Enumerated(EnumType.STRING)
  private UnidadMedida unidad;

  private LocalDate fechaVencimiento;

  @Enumerated(EnumType.STRING)
  private EstadoUso estadoDeUso;

  @ManyToOne
  @JoinColumn(name = "subcategoria_id", nullable = false)
  private SubCategoria subcategoria;

  protected Bien() {}

  public Bien(
      String descripcion,
      String foto,
      double cantidad,
      UnidadMedida unidad,
      LocalDate fechaVencimiento,
      EstadoUso estadoDeUso,
      SubCategoria subcategoria) {
    this.descripcion = descripcion;
    this.foto = foto;
    this.cantidad = cantidad;
    this.unidad = unidad;
    this.fechaVencimiento = fechaVencimiento;
    this.estadoDeUso = estadoDeUso == null ? EstadoUso.NO_APLICA : estadoDeUso;
    this.subcategoria = Objects.requireNonNull(subcategoria, "subcategoria no puede ser null");
  }

  public SubCategoria getSubcategoria() {
    return subcategoria;
  }

  public String getDescripcion() {
    return descripcion;
  }

  public String getFoto() {
    return foto;
  }

  public double getCantidad() {
    return cantidad;
  }

  public UnidadMedida getUnidad() {
    return unidad;
  }

  public boolean esPerecedero() {
    return fechaVencimiento != null;
  }

  public LocalDate getFechaVencimiento() {
    return fechaVencimiento;
  }

  /**
   * Devuelve el estado de uso del bien.
   *
   * @return el estado de uso; {@link EstadoUso#NO_APLICA} si no se indicó, nunca {@code null}
   */
  public EstadoUso getEstadoDeUso() {
    // Las filas cargadas por JPA no pasan por el constructor.
    return estadoDeUso == null ? EstadoUso.NO_APLICA : estadoDeUso;
  }

  /**
   * Clasificación del bien que decide con qué otros bienes puede compartir una donación.
   *
   * @param subcategoria subcategoría del bien
   * @param fechaVencimiento fecha de vencimiento, o {@code null} si no es perecedero
   * @param estadoDeUso estado de uso, nunca {@code null}
   */
  public record Segmento(
      SubCategoria subcategoria, LocalDate fechaVencimiento, EstadoUso estadoDeUso) {}

  /**
   * Devuelve el segmento del bien: subcategoría, fecha de vencimiento y estado de uso.
   *
   * @return el segmento del bien
   */
  public Segmento segmento() {
    return new Segmento(subcategoria, fechaVencimiento, getEstadoDeUso());
  }

  /**
   * Indica si este bien puede compartir donación con otro.
   *
   * @param otro bien con el que se compara (no nulo)
   * @return {@code true} si ambos pertenecen al mismo segmento
   * @throws NullPointerException si {@code otro} es {@code null}
   */
  public boolean mismoSegmentoQue(Bien otro) {
    return segmento().equals(Objects.requireNonNull(otro, "otro no puede ser null").segmento());
  }

  /**
   * Indica si el bien pertenece a la subcategoría indicada.
   *
   * @param otraSubcategoria subcategoría con la que se compara (no nula)
   * @return {@code true} si el bien pertenece a esa subcategoría
   * @throws NullPointerException si {@code otraSubcategoria} es {@code null}
   */
  public boolean esDeSubcategoria(SubCategoria otraSubcategoria) {
    return this.subcategoria.equals(
        Objects.requireNonNull(otraSubcategoria, "otraSubcategoria no puede ser null"));
  }

  /**
   * Indica si el bien se mide en la unidad indicada.
   *
   * @param otraUnidad unidad con la que se compara (no nula)
   * @return {@code true} si el bien se mide en esa unidad
   * @throws NullPointerException si {@code otraUnidad} es {@code null}
   */
  public boolean tieneUnidad(UnidadMedida otraUnidad) {
    return this.unidad.equals(Objects.requireNonNull(otraUnidad, "unidad no puede ser null"));
  }
}
