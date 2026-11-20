package ar.edu.utn.donatrack.api.error;

import ar.edu.utn.donatrack.domain.donantes.DocumentoEnUso;
import ar.edu.utn.donatrack.domain.donantes.DonantesRepository;
import ar.edu.utn.donatrack.web.PaginasDeError;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.exc.StreamReadException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import io.javalin.Javalin;
import io.javalin.http.BadRequestResponse;
import io.javalin.http.Context;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import javax.persistence.PersistenceException;

public final class ApiExceptionHandler {
  private ApiExceptionHandler() {}

  public static void register(Javalin app, Clock clock) {
    app.exception(ApiException.class, (exception, ctx) -> write(ctx, clock, exception));
    app.exception(
        BadRequestResponse.class,
        (exception, ctx) ->
            write(
                ctx,
                clock,
                new ApiException(
                    400, "MALFORMED_REQUEST", "El cuerpo o los parámetros son inválidos.")));
    // Javalin deja pasar el error de Jackson de bodyAsClass (JSON mal formado o incompleto, un campo
    // desconocido o de otro tipo): es un cuerpo inválido, no un error interno. Al leer un arreglo,
    // Jackson envuelve el error del elemento en un JsonMappingException genérico (por ejemplo un
    // JsonEOFException para "[{"), así que se mira la cadena de causas. Un error al serializar la
    // respuesta no tiene causas de lectura y sigue siendo un 500.
    app.exception(
        JsonProcessingException.class,
        (exception, ctx) ->
            write(
                ctx,
                clock,
                esErrorDeLectura(exception)
                    ? new ApiException(
                        400, "MALFORMED_REQUEST", "El cuerpo o los parámetros son inválidos.")
                    : errorInterno()));
    app.exception(
        IllegalArgumentException.class,
        (exception, ctx) ->
            write(ctx, clock, new ApiException(400, "INVALID_ARGUMENT", exception.getMessage())));
    app.exception(
        DocumentoEnUso.class,
        (exception, ctx) -> write(ctx, clock, ApiException.conflict(exception.getMessage())));
    app.exception(
        IllegalStateException.class,
        (exception, ctx) ->
            write(ctx, clock, new ApiException(409, "INVALID_STATE", exception.getMessage())));
    // Dos altas con el mismo documento a la vez: la base frena la segunda al confirmar.
    app.exception(
        PersistenceException.class,
        (exception, ctx) ->
            write(
                ctx,
                clock,
                DonantesRepository.esDocumentoRepetido(exception)
                    ? ApiException.conflict(DocumentoEnUso.MENSAJE)
                    : errorInterno()));
    app.exception(Exception.class, (exception, ctx) -> write(ctx, clock, errorInterno()));
    app.error(
        404,
        ctx -> {
          if (PaginasDeError.esApi(ctx) && ctx.contentType() == null) {
            write(
                ctx,
                clock,
                new ApiException(404, "ROUTE_NOT_FOUND", "La ruta solicitada no existe."));
          }
        });
    app.error(
        405,
        ctx -> {
          if (PaginasDeError.esApi(ctx) && ctx.contentType() == null) {
            write(
                ctx,
                clock,
                new ApiException(405, "METHOD_NOT_ALLOWED", "El método HTTP no está permitido."));
          }
        });
  }

  private static boolean esErrorDeLectura(Throwable exception) {
    for (Throwable causa = exception; causa != null; causa = causa.getCause()) {
      if (causa instanceof StreamReadException || causa instanceof MismatchedInputException) {
        return true;
      }
    }
    return false;
  }

  private static ApiException errorInterno() {
    return new ApiException(
        500, "INTERNAL_ERROR", "Ocurrió un error interno al procesar la solicitud.");
  }

  private static void write(Context ctx, Clock clock, ApiException exception) {
    // Fuera de la API solo se fija el código: la página de error (PaginasDeError) arma la vista.
    if (!PaginasDeError.esApi(ctx)) {
      ctx.status(exception.getStatus());
      return;
    }
    ctx.status(exception.getStatus())
        .json(
            new ApiError(
                Instant.now(clock),
                exception.getStatus(),
                reason(exception.getStatus()),
                exception.getCode(),
                exception.getMessage(),
                ctx.path(),
                exception.getDetails() == null ? List.of() : exception.getDetails()));
  }

  private static String reason(int status) {
    return switch (status) {
      case 400 -> "Bad Request";
      case 404 -> "Not Found";
      case 405 -> "Method Not Allowed";
      case 409 -> "Conflict";
      default -> "Internal Server Error";
    };
  }
}
