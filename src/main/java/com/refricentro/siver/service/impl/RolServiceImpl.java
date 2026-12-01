package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.Rol;
import com.refricentro.siver.repository.IGenericRepository;
import com.refricentro.siver.repository.RolRepository;
import com.refricentro.siver.service.RolService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
public class RolServiceImpl extends ServicioSoftDelete<Rol, Integer>
        implements RolService {

    private final RolRepository rolRepository;

    public RolServiceImpl(RolRepository rolRepository) {
        this.rolRepository = rolRepository;
    }

    @Override
    protected IGenericRepository<Rol, Integer> getRepo() {
        return rolRepository;
    }

    @Override
    protected String nombreRecurso() {
        return "Rol";
    }

    @Override
    protected void copiarDatos(Rol origen, Rol destino) {
        destino.setNombre(origen.getNombre());
        destino.setDescripcion(origen.getDescripcion());
    }

    /** Un rol con usuarios activos no se desactiva: esos usuarios se quedarian sin permisos. */
    @Override
    public void eliminar(Integer id) {
        long usuarios = rolRepository.contarUsuariosActivos(id);
        if (usuarios > 0) {
            throw new IllegalArgumentException("No se puede desactivar: " + usuarios
                    + " usuario(s) activo(s) tienen este rol. Asignales otro rol primero.");
        }
        super.eliminar(id);
    }

    /** Busqueda paginada con la consulta JPQL del repositorio. */
    @Override
    protected Page<Rol> buscar(String texto, Pageable pageable) {
        return rolRepository.buscar(texto, pageable);
    }
}
