package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.Categoria;
import com.refricentro.siver.repository.CategoriaRepository;
import com.refricentro.siver.repository.IGenericRepository;
import com.refricentro.siver.service.CategoriaService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CategoriaServiceImpl
        extends ServicioSoftDelete<Categoria, Integer>
        implements CategoriaService {

    private final CategoriaRepository repo;

    @Override
    protected IGenericRepository<Categoria, Integer> getRepo() {
        return repo;
    }

    @Override
    protected String nombreRecurso() {
        return "Categoria";
    }

    @Override
    protected void copiarDatos(Categoria origen, Categoria destino) {
        destino.setNombre(origen.getNombre());
        destino.setDescripcion(origen.getDescripcion());
    }

    /**
     * Una categoria con productos activos no se desactiva: esos productos
     * quedarian en una categoria que ya no aparece en ningun lado.
     */
    @Override
    public void eliminar(Integer id) {
        long productos = repo.contarProductosActivos(id);
        if (productos > 0) {
            throw new IllegalArgumentException("No se puede desactivar: tiene " + productos
                    + " producto(s) activo(s). Muevelos a otra categoria o desactivalos primero.");
        }
        super.eliminar(id);
    }

    /** Busqueda paginada con la consulta JPQL del repositorio. */
    @Override
    protected Page<Categoria> buscar(String texto, Pageable pageable) {
        return repo.buscar(texto, pageable);
    }
}
