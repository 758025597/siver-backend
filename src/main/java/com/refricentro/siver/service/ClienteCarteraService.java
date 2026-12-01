package com.refricentro.siver.service;

import com.refricentro.siver.dto.ClienteCarteraResponse.Fila;
import com.refricentro.siver.dto.ClienteCarteraResponse.Historial;
import com.refricentro.siver.dto.ClienteCarteraResponse.Resumen;
import com.refricentro.siver.dto.PaginaResponse;

/**
 * La pantalla Clientes vista como CARTERA: quien compra, cuanto, cuando fue
 * la ultima vez y que ordenes tiene. Solo lectura (el CRUD sigue en
 * ClienteService).
 */
public interface ClienteCarteraService {

    /**
     * @param estado   ACTIVOS (por defecto), INACTIVOS o TODOS
     * @param segmento TODOS, NUEVOS (este mes), FRECUENTES (2+ compras),
     *                 SIN_VOLVER (no compra hace 90+ dias), SIN_COMPRAS
     * @param orden    RECIENTES, COMPRAS, MONTO, ULTIMA o NOMBRE
     */
    PaginaResponse<Fila> cartera(String buscar, String tipoDocumento, String estado, String segmento,
                                 String orden, int page, int size);

    Resumen resumen();

    Historial historial(Integer idCliente);

    /** Vuelve a activar un cliente desactivado. */
    void activar(Integer idCliente);
}
