package com.refricentro.siver.service;

import com.refricentro.siver.dto.DashboardGeneralResponse;
import com.refricentro.siver.dto.DashboardInventarioResponse;
import com.refricentro.siver.dto.DashboardProductosResponse;
import java.time.LocalDate;

/**
 * Los tres dashboards. Todos reciben un periodo (desde - hasta, ambos
 * incluidos). Si no se manda, es el dia de hoy. Lanzan
 * IllegalArgumentException (400) si 'hasta' es posterior a hoy, si 'desde'
 * es posterior a 'hasta' o si el periodo pasa de un año.
 */
public interface DashboardService {

    /** Indicadores generales, filtrados segun el rol de quien los pide. */
    DashboardGeneralResponse general(String rol, LocalDate desde, LocalDate hasta);

    /** Estado del stock y productos por reponer. */
    DashboardInventarioResponse inventario(LocalDate desde, LocalDate hasta);

    /** Ranking de productos mas vendidos. */
    DashboardProductosResponse productos(LocalDate desde, LocalDate hasta);
}
