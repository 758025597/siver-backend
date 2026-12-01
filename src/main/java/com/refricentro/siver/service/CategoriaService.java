package com.refricentro.siver.service;

import com.refricentro.siver.model.Categoria;

public interface CategoriaService extends CrudService<Categoria, Integer> {

    /** Reactiva una categoria desactivada. */
    void activar(Integer id);
}