package com.refricentro.siver.controller;

import com.refricentro.siver.dto.OrdenServicioRequest;
import com.refricentro.siver.dto.OrdenServicioResponse;
import com.refricentro.siver.dto.OrdenTableroResponse;
import com.refricentro.siver.dto.PaginaResponse;
import com.refricentro.siver.model.OrdenServicio;
import com.refricentro.siver.service.ClienteService;
import com.refricentro.siver.service.EstadoOrdenService;
import com.refricentro.siver.service.OrdenServicioService;
import com.refricentro.siver.service.UsuarioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints de las ordenes de servicio tecnico.
 *
 * Hereda los 5 del CRUD de ControladorGenerico, pero el DELETE NO borra:
 * el servicio lo sobrescribe para mover la orden al estado "Cancelado".
 * Una orden es historial de atencion al cliente y no se puede perder.
 *
 * Inyecta ClienteService, UsuarioService y EstadoOrdenService solo para
 * validar que los ids que llegan existan, y asi responder 404 con un
 * mensaje claro en vez de dejar que reviente la llave foranea.
 */
@Tag(name = "Ordenes de servicio", description = "Ordenes del servicio tecnico y su flujo de estados.")
@RestController
@RequestMapping("/api/ordenes-servicio")
@RequiredArgsConstructor
public class OrdenServicioController
        extends ControladorGenerico<OrdenServicio, Integer,
        OrdenServicioRequest, OrdenServicioResponse> {

    private final OrdenServicioService ordenServicioService;
    private final ClienteService clienteService;
    private final UsuarioService usuarioService;
    private final EstadoOrdenService estadoOrdenService;

    @Qualifier("ordenServicioMapper")
    private final ModelMapper mapper;

    @Override
    protected OrdenServicioService getServicio() {
        return ordenServicioService;
    }

    @Override
    protected ModelMapper getMapper() {
        return mapper;
    }

    @Override
    protected Integer obtenerId(OrdenServicio orden) {
        return orden.getIdOrden();
    }

    /** Agrega lo que ModelMapper no arma solo: nombre del tecnico y paso del estado. */
    @Override
    protected OrdenServicioResponse aRespuesta(OrdenServicio orden) {
        OrdenServicioResponse r = super.aRespuesta(orden);
        r.setNombreTecnico(orden.getTecnico().getNombres() + " " + orden.getTecnico().getApellidos());
        r.setOrdenFlujo(orden.getEstado().getOrdenFlujo().intValue());
        return r;
    }

    /** ModelMapper copia los datos del equipo; cliente, tecnico y estado se buscan aparte. */
    @Override
    protected OrdenServicio aEntidad(OrdenServicioRequest request) {
        OrdenServicio orden = super.aEntidad(request);
        // Se validan de verdad: si no existen, responde 404 y no 409.
        orden.setCliente(clienteService.buscarPorId(request.getIdCliente()));
        orden.setTecnico(usuarioService.buscarPorId(request.getIdUsuario()));
        // Al crear, si no mandan estado se asume el primero del flujo.
        orden.setEstado(request.getIdEstado() != null
                ? estadoOrdenService.buscarPorId(request.getIdEstado())
                : estadoOrdenService.listarEnOrdenDeFlujo().getFirst());
        return orden;
    }

    /**
     * PATCH /api/ordenes-servicio/{id}/estado/{idEstado} - mueve la orden por el flujo.
     *
     * Al pasar a un estado final, el trigger trg_orden_before_update exige
     * diagnostico y costo_final, y pone la fecha de entrega real solo.
     */
    @Operation(summary = "Cambia el estado de una orden")
    @PatchMapping("/{id}/estado/{idEstado}")
    public ResponseEntity<OrdenServicioResponse> cambiarEstado(@PathVariable Integer id,
                                                               @PathVariable Integer idEstado) {
        return ResponseEntity.ok(aRespuesta(ordenServicioService.cambiarEstado(id, idEstado)));
    }

    /**
     * GET /api/ordenes-servicio/tablero - la tabla de la pantalla Ordenes.
     *
     * grupo: EN_CURSO (por defecto), LISTAS, VENCIDAS, ENTREGADAS, CANCELADAS o TODAS.
     * desde/hasta filtran por fecha de ingreso. Un TECNICO solo ve las suyas.
     */
    @Operation(summary = "Ordenes filtradas por grupo, estado, tecnico y fechas de ingreso")
    @GetMapping("/tablero")
    public ResponseEntity<PaginaResponse<OrdenServicioResponse>> tablero(
            @RequestParam(required = false) String buscar,
            @RequestParam(defaultValue = "EN_CURSO") String grupo,
            @RequestParam(required = false) Integer idEstado,
            @RequestParam(required = false) Integer idTecnico,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        List<OrdenServicio> todas = ordenServicioService.tablero(buscar, grupo, idEstado, idTecnico, desde, hasta);
        int tamano = Math.max(1, Math.min(size, 50));
        int pagina = Math.max(page, 0);
        int inicio = Math.min(pagina * tamano, todas.size());
        int fin = Math.min(inicio + tamano, todas.size());
        return ResponseEntity.ok(PaginaResponse.de(
                new PageImpl<>(todas.subList(inicio, fin), PageRequest.of(pagina, tamano), todas.size()),
                this::aRespuesta));
    }

    @Operation(summary = "Resumen para las tarjetas de la pantalla Ordenes")
    @GetMapping("/tablero/resumen")
    public ResponseEntity<OrdenTableroResponse.Resumen> resumen() {
        return ResponseEntity.ok(ordenServicioService.resumen());
    }

    /** PATCH /api/ordenes-servicio/{id}/cancelar  { "motivo": "..." }  (solo ADMINISTRADOR). */
    @Operation(summary = "Cancela una orden con un motivo")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @PatchMapping("/{id}/cancelar")
    public ResponseEntity<OrdenServicioResponse> cancelar(@PathVariable Integer id,
                                                          @RequestBody OrdenTableroResponse.Cancelacion datos) {
        return ResponseEntity.ok(aRespuesta(ordenServicioService.cancelar(id, datos.motivo())));
    }
}
