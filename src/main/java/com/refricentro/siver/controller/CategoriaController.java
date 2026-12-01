package com.refricentro.siver.controller;

import com.refricentro.siver.dto.CategoriaRequest;
import com.refricentro.siver.dto.CategoriaResponse;
import com.refricentro.siver.model.Categoria;
import com.refricentro.siver.service.CategoriaService;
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

@Tag(name = "Categorias", description = "Categorias de productos. DELETE es logico (activo = false).")
@RestController
@RequestMapping("/api/categorias")
@RequiredArgsConstructor
public class CategoriaController
        extends ControladorGenerico<Categoria, Integer, CategoriaRequest, CategoriaResponse> {

    private final CategoriaService servicio;

    @Qualifier("defaultMapper")
    private final ModelMapper mapper;

    @Override
    protected CategoriaService getServicio() {
        return servicio;
    }

    @Override
    protected ModelMapper getMapper() {
        return mapper;
    }

    @Override
    protected Integer obtenerId(Categoria categoria) {
        return categoria.getIdCat();
    }

    /** PATCH /api/categorias/{id}/activar (solo ADMINISTRADOR, ver SecurityConfig). */
    @Operation(summary = "Reactiva una categoria desactivada")
    @PatchMapping("/{id}/activar")
    public ResponseEntity<Void> activar(@PathVariable Integer id) {
        servicio.activar(id);
        return ResponseEntity.noContent().build();
    }
}
