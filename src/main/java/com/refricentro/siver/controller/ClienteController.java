package com.refricentro.siver.controller;

import com.refricentro.siver.dto.ClienteRequest;
import com.refricentro.siver.dto.ClienteCarteraResponse;
import com.refricentro.siver.dto.ClienteResponse;
import com.refricentro.siver.dto.PaginaResponse;
import com.refricentro.siver.model.Cliente;
import com.refricentro.siver.service.ClienteCarteraService;
import com.refricentro.siver.service.ClienteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Clientes: el CRUD de siempre (ControladorGenerico) mas la CARTERA:
 *
 *   GET   /api/clientes/cartera           tabla con compras, total y ultima compra
 *   GET   /api/clientes/cartera/resumen   tarjetas: activos, nuevos, frecuentes...
 *   GET   /api/clientes/{id}/historial    ultimas ventas y ordenes del cliente
 *   PATCH /api/clientes/{id}/activar      reactivar un cliente (solo ADMINISTRADOR)
 */
@Tag(name = "Clientes", description = "Clientes con DNI, RUC o CE. DELETE es logico.")
@RestController
@RequestMapping("/api/clientes")
@RequiredArgsConstructor
public class ClienteController
        extends ControladorGenerico<Cliente, Integer, ClienteRequest, ClienteResponse> {

    private final ClienteService servicio;
    private final ClienteCarteraService cartera;

    @Qualifier("defaultMapper")
    private final ModelMapper mapper;

    @Override
    protected ClienteService getServicio() {
        return servicio;
    }

    @Override
    protected ModelMapper getMapper() {
        return mapper;
    }

    @Override
    protected Integer obtenerId(Cliente cliente) {
        return cliente.getIdCliente();
    }

    @Operation(summary = "Cartera de clientes: compras, total y ultima compra de cada uno")
    @GetMapping("/cartera")
    public ResponseEntity<PaginaResponse<ClienteCarteraResponse.Fila>> cartera(
            @RequestParam(required = false) String buscar,
            @RequestParam(required = false) String tipoDocumento,
            @RequestParam(defaultValue = "ACTIVOS") String estado,
            @RequestParam(defaultValue = "TODOS") String segmento,
            @RequestParam(defaultValue = "RECIENTES") String orden,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(cartera.cartera(buscar, tipoDocumento, estado, segmento, orden, page, size));
    }

    @Operation(summary = "Resumen de la cartera para las tarjetas")
    @GetMapping("/cartera/resumen")
    public ResponseEntity<ClienteCarteraResponse.Resumen> resumen() {
        return ResponseEntity.ok(cartera.resumen());
    }

    @Operation(summary = "Ultimas ventas y ordenes de un cliente")
    @GetMapping("/{id}/historial")
    public ResponseEntity<ClienteCarteraResponse.Historial> historial(@PathVariable Integer id) {
        return ResponseEntity.ok(cartera.historial(id));
    }

    @Operation(summary = "Reactiva un cliente desactivado", description = "Solo ADMINISTRADOR.")
    @PreAuthorize("hasRole('ADMINISTRADOR')")
    @PatchMapping("/{id}/activar")
    public ResponseEntity<Void> activar(@PathVariable Integer id) {
        cartera.activar(id);
        return ResponseEntity.noContent().build();
    }
}
