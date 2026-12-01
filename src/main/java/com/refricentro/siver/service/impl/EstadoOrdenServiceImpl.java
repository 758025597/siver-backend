package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.EstadoOrden;
import com.refricentro.siver.repository.EstadoOrdenRepository;
import com.refricentro.siver.repository.IGenericRepository;
import com.refricentro.siver.service.EstadoOrdenService;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EstadoOrdenServiceImpl
        extends ServicioGenerico<EstadoOrden, Integer>
        implements EstadoOrdenService {

    private final EstadoOrdenRepository estadoOrdenRepository;

    public EstadoOrdenServiceImpl(EstadoOrdenRepository estadoOrdenRepository) {
        this.estadoOrdenRepository = estadoOrdenRepository;
    }

    @Override
    protected IGenericRepository<EstadoOrden, Integer> getRepo() {
        return estadoOrdenRepository;
    }

    @Override
    protected String nombreRecurso() {
        return "EstadoOrden";
    }

    /** El sistema busca este estado por nombre para cancelar ordenes. */
    private static final String CANCELADO = "Cancelado";

    /**
     * No se borra un estado que alguna orden usa (perderia su historial) ni
     * "Cancelado", que el sistema necesita para cancelar ordenes.
     */
    @Override
    @Transactional
    public void eliminar(Integer id) {
        EstadoOrden estado = buscarPorId(id);
        if (CANCELADO.equalsIgnoreCase(estado.getNombre())) {
            throw new IllegalArgumentException("'Cancelado' lo usa el sistema para cancelar ordenes: no se puede eliminar.");
        }
        long ordenes = estadoOrdenRepository.contarOrdenes(id);
        if (ordenes > 0) {
            throw new IllegalArgumentException("No se puede eliminar: " + ordenes
                    + " orden(es) estan o pasaron por '" + estado.getNombre() + "'.");
        }
        super.eliminar(id);
    }

    /** "Cancelado" no se renombra ni deja de ser final. */
    @Override
    @Transactional
    public EstadoOrden actualizar(Integer id, EstadoOrden datos) {
        EstadoOrden actual = buscarPorId(id);
        if (CANCELADO.equalsIgnoreCase(actual.getNombre())
                && (!CANCELADO.equalsIgnoreCase(datos.getNombre()) || !Boolean.TRUE.equals(datos.getEsFinal()))) {
            throw new IllegalArgumentException("'Cancelado' lo usa el sistema: se puede cambiar su descripcion u orden, "
                    + "pero no su nombre ni dejar de ser final.");
        }
        return super.actualizar(id, datos);
    }

    @Override
    protected void copiarDatos(EstadoOrden origen, EstadoOrden destino) {
        destino.setNombre(origen.getNombre());
        destino.setDescripcion(origen.getDescripcion());
        destino.setOrdenFlujo(origen.getOrdenFlujo());
        destino.setEsFinal(origen.getEsFinal());
    }

    @Override
    @Transactional(readOnly = true)
    public List<EstadoOrden> listarEnOrdenDeFlujo() {
        return estadoOrdenRepository.findAllByOrderByOrdenFlujoAsc();
    }

    /** Busqueda paginada con la consulta JPQL del repositorio. */
    @Override
    protected Page<EstadoOrden> buscar(String texto, Pageable pageable) {
        return estadoOrdenRepository.buscar(texto, pageable);
    }
}
