package com.refricentro.siver.service;

import com.refricentro.siver.dto.OrdenTableroResponse;
import com.refricentro.siver.model.OrdenServicio;
import java.time.LocalDate;
import java.util.List;

/**
 * Ordenes de servicio tecnico. Ademas del CRUD (ver CrudService):
 *
 *   cambiarEstado  mueve la orden por el flujo (solo hacia adelante)
 *   cancelar       la pasa a "Cancelado" con un motivo (solo ADMINISTRADOR)
 *   tablero        la lista filtrada de la pantalla Ordenes
 *   resumen        las tarjetas de arriba
 */
public interface OrdenServicioService extends CrudService<OrdenServicio, Integer> {

    OrdenServicio cambiarEstado(Integer idOrden, Integer idEstado);

    OrdenServicio cancelar(Integer idOrden, String motivo);

    /**
     * @param grupo EN_CURSO (por defecto), LISTAS, VENCIDAS, ENTREGADAS, CANCELADAS o TODAS
     */
    List<OrdenServicio> tablero(String buscar, String grupo, Integer idEstado, Integer idTecnico,
                                LocalDate desde, LocalDate hasta);

    OrdenTableroResponse.Resumen resumen();
}
