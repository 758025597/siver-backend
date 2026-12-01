package com.refricentro.siver.controller;

import com.refricentro.siver.dto.RolRequest;
import com.refricentro.siver.dto.RolResponse;
import com.refricentro.siver.model.Rol;
import com.refricentro.siver.service.RolService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints de rol.
 *
 * Los 5 del CRUD los hereda de ControladorGenerico:
 *   GET    /api/roles
 *   GET    /api/roles/{id}
 *   POST   /api/roles
 *   PUT    /api/roles/{id}
 *   DELETE /api/roles/{id}   -> borrado logico, deja activo = false
 *
 * Aqui solo se elige el mapper y se escriben los endpoints extra.
 */
@Tag(name = "Roles", description = "Roles de los usuarios del sistema. DELETE es logico.")
@RestController
@RequestMapping("/api/roles")
@RequiredArgsConstructor
public class RolController
        extends ControladorGenerico<Rol, Integer, RolRequest, RolResponse> {

    private final RolService rolService;

    @Qualifier("rolMapper")
    private final ModelMapper mapper;

    @Override
    protected RolService getServicio() {
        return rolService;
    }

    @Override
    protected ModelMapper getMapper() {
        return mapper;
    }

    /** PATCH /{id}/activar: reactivar (solo ADMINISTRADOR, ver SecurityConfig). */
    @PatchMapping("/{id}/activar")
    public ResponseEntity<Void> activar(@PathVariable Integer id) {
        rolService.activar(id);
        return ResponseEntity.noContent().build();
    }

    @Override
    protected Integer obtenerId(Rol rol) {
        return rol.getIdRol();
    }
}
