package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.importacion.Importacion;
import ar.edu.utn.donatrack.domain.importacion.ImportadorDonantes;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.javalin.http.Context;
import io.javalin.http.UploadedFile;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

/** Importación de donantes desde CSV (#60). */
public class ImportacionesController {
  private final ImportadorDonantes importador;

  public ImportacionesController(ImportadorDonantes importador) {
    this.importador = importador;
  }

  public void routes() {
    get("/importaciones", this::importaciones, Role.ADMIN);
    post("/importaciones", this::importar, Role.ADMIN);
  }

  private void importaciones(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    Map<String, Object> modelo = Vistas.modelo(usuario);
    List<Importacion> recientes = importador.recientes();
    modelo.put("importaciones", recientes);
    modelo.put("enCurso", recientes.stream().anyMatch(Importacion::isEnCurso));
    ctx.render("admin-importar", modelo);
  }

  private void importar(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    UploadedFile archivo = ctx.uploadedFile("archivo");
    if (archivo == null
        || archivo.size() == 0
        || !archivo.filename().toLowerCase().endsWith(".csv")) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("importaciones", importador.recientes());
      modelo.put("error", "Elegí un archivo .csv.");
      ctx.status(400).render("admin-importar", modelo);
      return;
    }
    // El archivo se copia a disco: el pedido HTTP termina antes que la importación.
    Path temporal;
    try (InputStream contenido = archivo.content()) {
      temporal = Files.createTempFile("donatrack-importacion-", ".csv");
      Files.copy(contenido, temporal, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    importador.iniciar(archivo.filename(), temporal);
    ctx.redirect("/importaciones");
  }
}
