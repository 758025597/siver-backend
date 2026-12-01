package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.Proveedor;
import com.refricentro.siver.repository.IGenericRepository;
import com.refricentro.siver.repository.ProveedorRepository;
import com.refricentro.siver.service.ProveedorService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ProveedorServiceImpl
        extends ServicioSoftDelete<Proveedor, Integer>
        implements ProveedorService {

    private final ProveedorRepository repo;

    @Override
    protected IGenericRepository<Proveedor, Integer> getRepo() {
        return repo;
    }

    @Override
    protected String nombreRecurso() {
        return "Proveedor";
    }

    /**
     * Un proveedor que todavia abastece productos activos no se desactiva:
     * la lista de compra y la reposicion dependen de el.
     */
    @Override
    public void eliminar(Integer id) {
        long productos = repo.contarProductosActivos(id);
        if (productos > 0) {
            throw new IllegalArgumentException("No se puede desactivar: abastece " + productos
                    + " producto(s) activo(s). Asignales otro proveedor o desactivalos primero.");
        }
        super.eliminar(id);
    }

    @Override
    protected void copiarDatos(Proveedor origen, Proveedor destino) {
        destino.setRuc(origen.getRuc());
        destino.setRazonSocial(origen.getRazonSocial());
        destino.setContacto(origen.getContacto());
        destino.setTelefono(origen.getTelefono());
        destino.setCorreo(origen.getCorreo());
        destino.setDireccion(origen.getDireccion());
    }

    /** Busqueda paginada con la consulta JPQL del repositorio. */
    @Override
    protected Page<Proveedor> buscar(String texto, Pageable pageable) {
        return repo.buscar(texto, pageable);
    }
}
