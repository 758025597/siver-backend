package com.refricentro.siver.service;

import com.refricentro.siver.model.Proveedor;

public interface ProveedorService extends CrudService<Proveedor, Integer> {

    /** Reactiva un proveedor desactivado. */
    void activar(Integer id);
}