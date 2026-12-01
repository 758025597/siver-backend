package com.refricentro.siver.exception;

import lombok.extern.slf4j.Slf4j;
import java.util.HashMap;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Atrapa las excepciones de TODOS los controladores y las convierte en
 * respuestas JSON ordenadas.
 *
 * Sin esto, pedir un producto que no existe devuelve un stacktrace de 200
 * lineas con un 500, en vez de un 404 limpio.
 */
@Slf4j
@RestControllerAdvice
public class ManejadorGlobalErrores {

    /** 404 - se pidio un registro que no existe. */
    @ExceptionHandler(RecursoNoEncontradoException.class)
    public ResponseEntity<ErrorRespuesta> noEncontrado(RecursoNoEncontradoException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorRespuesta.de(404, "No encontrado", ex.getMessage()));
    }

    /** 404 - la ruta no existe (por ejemplo /api/ventas/abc/xyz). Sin esto salia un 500. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorRespuesta> rutaInexistente(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ErrorRespuesta.de(404, "No encontrado",
                        "La ruta /" + ex.getResourcePath() + " no existe"));
    }

    /** 400 - fallaron las validaciones del @Valid (@NotBlank, @Email, @Size...). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorRespuesta> validacion(MethodArgumentNotValidException ex) {
        Map<String, String> campos = new HashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> campos.put(e.getField(), e.getDefaultMessage()));

        ErrorRespuesta cuerpo = new ErrorRespuesta(
                java.time.LocalDateTime.now(), 400, "Datos invalidos",
                "Revisa los campos marcados", campos);

        return ResponseEntity.badRequest().body(cuerpo);
    }

    /**
     * 400 - el valor de la URL no es del tipo esperado.
     *
     * Pasa al pedir /api/productos/abc: el id se espera Integer y llega
     * texto. Antes se iba al 500 generico. Afecta a los 11 modulos, porque
     * todos tienen endpoints con /{id}.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorRespuesta> tipoIncorrecto(MethodArgumentTypeMismatchException ex) {
        String esperado = ex.getRequiredType() != null
                ? ex.getRequiredType().getSimpleName()
                : "valor valido";
        String mensaje = "El parametro '" + ex.getName() + "' debe ser de tipo "
                + esperado + ", pero llego: " + ex.getValue();
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.de(400, "Parametro invalido", mensaje));
    }

    /**
     * 400 - falta un parametro obligatorio de la URL.
     *
     * Pasa con /api/ordenes-servicio/rango-fechas sin ?desde= o sin ?hasta=.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorRespuesta> parametroFaltante(MissingServletRequestParameterException ex) {
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.de(400, "Parametro faltante",
                        "Falta el parametro '" + ex.getParameterName() + "'"));
    }

    /**
     * 400 - un dato que llega bien escrito pero no tiene sentido, por ejemplo
     * un rango de fechas donde 'desde' es posterior a 'hasta'. Lo lanzan los
     * servicios con un mensaje pensado para el usuario.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorRespuesta> argumentoInvalido(IllegalArgumentException ex) {
        // Hibernate tambien lanza IllegalArgumentException (consulta mal
        // escrita): eso es un error del programa, no del usuario.
        if (ex.getClass().getName().startsWith("org.hibernate")) {
            return general(ex);
        }
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.de(400, "Dato invalido", ex.getMessage()));
    }

    /**
     * 400 - se pidio ordenar por un campo que la entidad no tiene.
     *
     * Pasa con /api/clientes/paginado?sort=noExiste,asc. Sin este handler se
     * iba al 500 generico, cuando el error es del que hizo la peticion.
     */
    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<ErrorRespuesta> ordenInvalido(PropertyReferenceException ex) {
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.de(400, "Orden invalido",
                        "No se puede ordenar por '" + ex.getPropertyName() + "'"));
    }

    /**
     * 409 - choca con una restriccion de la base de datos.
     *
     * En este proyecto se dispara sobre todo por:
     *  - UNIQUE repetido (dni, correo, ruc, codigo de producto)
     *  - ON DELETE RESTRICT: intentar borrar algo que tiene hijos
     *  - los CHECK de las tablas (por ejemplo precio_venta >= precio_compra)
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorRespuesta> integridad(DataIntegrityViolationException ex) {
        String detalle = mensajeDeLaBase(ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ErrorRespuesta.de(409, "Conflicto con la base de datos", detalle));
    }

    /**
     * 400 - cualquier otro rechazo de la base que no sea de integridad.
     *
     * El caso tipico: un trigger que rechaza la operacion con RAISE EXCEPTION
     * (por ejemplo 'Stock insuficiente para completar la venta.'). Eso NO es
     * una DataIntegrityViolationException y sin este handler se iria al 500.
     *
     * Va despues del handler de integridad a proposito: Spring elige
     * siempre el handler mas especifico que calce.
     */
    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorRespuesta> baseDeDatos(DataAccessException ex) {
        String detalle = mensajeDeLaBase(ex);
        return ResponseEntity.badRequest()
                .body(ErrorRespuesta.de(400, "Dato rechazado por la base de datos", detalle));
    }

    /**
     * Deja solo la parte util del mensaje de PostgreSQL.
     *
     * PostgreSQL responde, por ejemplo:
     *   ERROR: Stock insuficiente para completar la venta.
     *     Where: PL/pgSQL function fn_detalle_venta_before_insert() line 13 at RAISE
     *
     * Se quita el "ERROR:" del inicio y la linea "Where:" (donde fallo por
     * dentro, que al usuario no le sirve). Se conserva "Detail:", que en un
     * UNIQUE repetido dice que valor choco.
     */
    private static String mensajeDeLaBase(DataAccessException ex) {
        String crudo = ex.getMostSpecificCause().getMessage();
        if (crudo == null) {
            return "La base de datos rechazo la operacion";
        }
        StringBuilder limpio = new StringBuilder();
        for (String linea : crudo.split("\\R")) {
            String l = linea.strip();
            if (l.isEmpty() || l.startsWith("Where:") || l.startsWith("Dónde:")) {
                continue;
            }
            l = l.replaceFirst("^ERROR:\\s*", "").replaceFirst("^(Detail|Detalle):\\s*", "");
            limpio.append(limpio.isEmpty() ? "" : " ").append(l);
        }
        return limpio.toString();
    }

    /**
     * 405 - el endpoint existe pero no admite ese metodo HTTP.
     *
     * Es la respuesta correcta para las entidades que a proposito no tienen
     * las 4 operaciones: un POST o un DELETE sobre movimiento_inventario,
     * que es una bitacora de solo lectura.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorRespuesta> metodoNoPermitido(HttpRequestMethodNotSupportedException ex) {
        String permitidos = ex.getSupportedHttpMethods() == null ? "" :
                " Métodos permitidos: " + ex.getSupportedHttpMethods() + ".";
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ErrorRespuesta.de(405, "Metodo no permitido",
                        "Este recurso no admite " + ex.getMethod() + "." + permitidos));
    }

    /**
     * 403 - el rol del usuario no alcanza (un @PreAuthorize que no se cumple).
     *
     * Sin este handler, la excepcion caeria en el generico de abajo y saldria
     * como 500, cuando en realidad es un "no tienes permiso".
     */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ErrorRespuesta> sinPermiso(
            org.springframework.security.access.AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ErrorRespuesta.de(403, "Prohibido",
                        "Tu rol no tiene permiso para realizar esta accion."));
    }

    /**
     * 500 - cualquier otra cosa no prevista. El detalle tecnico va al log del
     * servidor; al usuario solo le llega un mensaje entendible (mostrar la
     * consulta o la clase que fallo daria pistas a un atacante).
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorRespuesta> general(Exception ex) {
        log.error("Error no previsto", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorRespuesta.de(500, "Error interno",
                        "Ocurrio un error inesperado. Intenta de nuevo o avisa al administrador."));
    }
}
