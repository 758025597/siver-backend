package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.Activable;
import org.springframework.transaction.annotation.Transactional;

public abstract class ServicioSoftDelete<T extends Activable, ID>
        extends ServicioGenerico<T, ID> {

    @Override
    @Transactional
    public void eliminar(ID id) {
        T entidad = buscarPorId(id);
        entidad.setActivo(false);
        getRepo().save(entidad);
    }

    /** Lo contrario de eliminar: el registro vuelve a estar activo. */
    @Transactional
    public void activar(ID id) {
        T entidad = buscarPorId(id);
        entidad.setActivo(true);
        getRepo().save(entidad);
    }
}
