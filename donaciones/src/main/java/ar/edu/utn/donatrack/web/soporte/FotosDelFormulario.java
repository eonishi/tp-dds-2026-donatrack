package ar.edu.utn.donatrack.web.soporte;

import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion;
import ar.edu.utn.donatrack.domain.fotos.FotosRecepcion.FotoSubida;
import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Las fotos de un {@code <input type="file" name="fotos">}, listas para {@link FotosRecepcion}. Las
 * usan la recepción de la entidad y las fotos que carga la administración.
 */
public final class FotosDelFormulario {
  private FotosDelFormulario() {}

  /**
   * @return las fotos subidas, sin los campos vacíos
   * @throws IllegalArgumentException si alguna pesa más de lo permitido
   */
  public static List<FotoSubida> de(Context ctx) {
    List<FotoSubida> subidas = new ArrayList<>();
    for (UploadedFile archivo : ctx.uploadedFiles("fotos")) {
      if (archivo.size() == 0) {
        continue;
      }
      if (archivo.size() > FotosRecepcion.TAMANIO_MAXIMO) {
        throw new IllegalArgumentException("La foto " + archivo.filename() + " pesa más de 5 MB.");
      }
      try (InputStream contenido = archivo.content()) {
        subidas.add(new FotoSubida(archivo.filename(), contenido.readAllBytes()));
      } catch (IOException e) {
        throw new UncheckedIOException(e);
      }
    }
    return subidas;
  }
}
