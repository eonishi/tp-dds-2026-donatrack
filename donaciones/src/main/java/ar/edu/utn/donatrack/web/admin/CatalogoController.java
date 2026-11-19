package ar.edu.utn.donatrack.web.admin;

import static io.javalin.apibuilder.ApiBuilder.get;
import static io.javalin.apibuilder.ApiBuilder.post;

import ar.edu.utn.donatrack.domain.bienes.Categoria;
import ar.edu.utn.donatrack.domain.bienes.SubCategoria;
import ar.edu.utn.donatrack.domain.bienes.SubcategoriasRepository;
import ar.edu.utn.donatrack.security.Role;
import ar.edu.utn.donatrack.security.Usuario;
import ar.edu.utn.donatrack.web.soporte.Formato;
import ar.edu.utn.donatrack.web.soporte.Vistas;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Catálogo de subcategorías de la administración: lo lista por categoría y suma entradas. */
public class CatalogoController implements WithSimplePersistenceUnit {
  private static final Map<String, String> AVISOS =
      Map.of("subcategoria", "Agregamos la subcategoría al catálogo.");

  private final SubcategoriasRepository subcategorias;

  public CatalogoController(SubcategoriasRepository subcategorias) {
    this.subcategorias = subcategorias;
  }

  public void routes() {
    get("/catalogo", this::catalogo, Role.ADMIN);
    post("/catalogo", this::crear, Role.ADMIN);
  }

  private void catalogo(Context ctx) {
    Map<String, Object> modelo = Vistas.modelo(Vistas.usuario(ctx));
    Optional.ofNullable(ctx.queryParam("ok"))
        .map(AVISOS::get)
        .ifPresent(aviso -> modelo.put("flash", aviso));
    render(ctx, modelo, "", null);
  }

  private void crear(Context ctx) {
    Usuario usuario = Vistas.usuario(ctx);
    String nombre = Optional.ofNullable(ctx.formParam("nombre")).orElse("").trim();
    Optional<Categoria> categoria = categoria(ctx.formParam("categoria"));
    try {
      if (nombre.isEmpty()) {
        throw new IllegalArgumentException("Indicá el nombre de la subcategoría.");
      }
      Categoria elegida =
          categoria.orElseThrow(() -> new IllegalArgumentException("Elegí una categoría."));
      withTransaction(
          () -> {
            // El mismo chequeo que el alta de la API (SubcategoriasController).
            if (subcategorias.buscarPorNombre(nombre).isPresent()) {
              throw new IllegalArgumentException("Ya existe una subcategoría con ese nombre.");
            }
            subcategorias.obtenerOrCrear(nombre, elegida, new HashMap<>());
          });
    } catch (IllegalArgumentException e) {
      Map<String, Object> modelo = Vistas.modelo(usuario);
      modelo.put("error", e.getMessage());
      ctx.status(400);
      render(ctx, modelo, nombre, categoria.orElse(null));
      return;
    }
    ctx.redirect("/catalogo?ok=subcategoria");
  }

  private void render(Context ctx, Map<String, Object> modelo, String nombre, Categoria elegida) {
    List<SubCategoria> todas = subcategorias.getSubcategorias();
    modelo.put(
        "grupos",
        Arrays.stream(Categoria.values())
            .map(
                c ->
                    new Grupo(
                        Formato.nombreCategoria(c),
                        todas.stream()
                            .filter(s -> s.getCategoria() == c)
                            .map(SubCategoria::getNombre)
                            .sorted(String.CASE_INSENSITIVE_ORDER)
                            .toList()))
            .toList());
    modelo.put(
        "categorias",
        Arrays.stream(Categoria.values())
            .map(c -> Vistas.opcion(c.name(), Formato.nombreCategoria(c), c == elegida))
            .toList());
    modelo.put("form", Map.of("nombre", nombre));
    ctx.render("catalogo", modelo);
  }

  private static Optional<Categoria> categoria(String valor) {
    try {
      return Optional.of(Categoria.valueOf(Optional.ofNullable(valor).orElse("")));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  /** Las subcategorías de una categoría (record con accesores para Handlebars). */
  public record Grupo(String categoria, List<String> subcategorias) {
    public String getCategoria() {
      return categoria;
    }

    public List<String> getSubcategorias() {
      return subcategorias;
    }
  }
}
