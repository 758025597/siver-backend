package com.refricentro.siver.controller;

import com.refricentro.siver.dto.ProveedorRequest;
import com.refricentro.siver.dto.ProveedorResponse;
import com.refricentro.siver.model.Proveedor;
import com.refricentro.siver.service.ProveedorService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Proveedores", description = "Proveedores con RUC de 11 digitos. DELETE es logico.")
@RestController
@RequestMapping("/api/proveedores")
@RequiredArgsConstructor
public class ProveedorController
        extends ControladorGenerico<Proveedor, Integer, ProveedorRequest, ProveedorResponse> {

    private final ProveedorService servicio;

    @Qualifier("defaultMapper")
    private final ModelMapper mapper;

    @Override
    protected ProveedorService getServicio() {
        return servicio;
    }

    @Override
    protected ModelMapper getMapper() {
        return mapper;
    }

    @Override
    protected Integer obtenerId(Proveedor proveedor) {
        return proveedor.getIdProveedor();
    }

    /** PATCH /api/proveedores/{id}/activar (solo ADMINISTRADOR, ver SecurityConfig). */
    @Operation(summary = "Reactiva un proveedor desactivado")
    @PatchMapping("/{id}/activar")
    public ResponseEntity<Void> activar(@PathVariable Integer id) {
        servicio.activar(id);
        return ResponseEntity.noContent().build();
    }
}
