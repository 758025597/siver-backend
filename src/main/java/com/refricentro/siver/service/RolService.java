package com.refricentro.siver.service;

import com.refricentro.siver.model.Rol;

/**
 * Operaciones disponibles sobre rol.
 *
 * Los 5 metodos del CRUD los hereda de CrudService, asi que aqui solo
 * se declara lo que es propio de esta entidad.
 */
public interface RolService extends CrudService<Rol, Integer> {

    /** Reactiva un rol desactivado. */
    void activar(Integer id);
}
