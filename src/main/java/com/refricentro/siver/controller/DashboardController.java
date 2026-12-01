package com.refricentro.siver.controller;

import com.refricentro.siver.dto.DashboardGeneralResponse;
import com.refricentro.siver.dto.DashboardInventarioResponse;
import com.refricentro.siver.dto.DashboardProductosResponse;
import com.refricentro.siver.security.UsuarioActual;
import com.refricentro.siver.service.DashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Los tres dashboards. Todos aceptan ?desde=AAAA-MM-DD&hasta=AAAA-MM-DD
 * (ambos incluidos; si no se mandan, es el dia de hoy).
 *
 *   GET /api/dashboard            general         cualquier rol (se adapta)
 *   GET /api/dashboard/inventario inventario      ADMINISTRADOR, VENDEDOR
 *   GET /api/dashboard/productos  por producto    ADMINISTRADOR, VENDEDOR
 *
 * Responde 400 si 'hasta' es posterior a hoy o 'desde' posterior a 'hasta'.
 * El rol NO llega como parametro (se podria falsificar): se toma del JWT.
 */
@Tag(name = "Dashboard", description = "Indicadores (KPI) por periodo: general, inventario y por producto.")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService servicio;
    private final UsuarioActual usuarioActual;

    @Operation(summary = "Dashboard general del periodo, adaptado al rol del usuario")
    @GetMapping
    public ResponseEntity<DashboardGeneralResponse> general(
            @Parameter(description = "Primer dia (AAAA-MM-DD)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Ultimo dia (AAAA-MM-DD), como maximo hoy")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok(servicio.general(usuarioActual.rol().orElse("SIN_ROL"), desde, hasta));
    }

    @Operation(summary = "Estado del inventario y productos por reponer")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR','VENDEDOR')")
    @GetMapping("/inventario")
    public ResponseEntity<DashboardInventarioResponse> inventario(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok(servicio.inventario(desde, hasta));
    }

    @Operation(summary = "Ranking de los productos mas vendidos del periodo")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR','VENDEDOR')")
    @GetMapping("/productos")
    public ResponseEntity<DashboardProductosResponse> productos(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok(servicio.productos(desde, hasta));
    }
}
