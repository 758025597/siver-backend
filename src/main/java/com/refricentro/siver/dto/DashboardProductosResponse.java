package com.refricentro.siver.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Dashboard POR PRODUCTO: que productos salen mas de la tienda en el periodo.
 *
 * Solo cuentan ventas EMITIDAS (las anuladas no) y productos ACTIVOS.
 *
 * La ganancia es aproximada: ingresos menos unidades x precio de compra
 * ACTUAL del producto (la base no guarda el costo que tenia el dia de cada
 * venta).
 */
public record DashboardProductosResponse(
        LocalDate desde,
        LocalDate hasta,
        long ventas,
        long unidadesVendidas,
        long productosVendidos,
        BigDecimal ingresos,
        BigDecimal ganancia,
        BigDecimal margen,
        long vendidosEnStockBajo,
        List<FilaProducto> productos) {

    public record FilaProducto(
            Integer idProducto,
            String codigo,
            String nombre,
            String categoria,
            long ventas,
            long unidades,
            BigDecimal ingresos,
            BigDecimal ganancia,
            BigDecimal margen,
            BigDecimal participacion,
            int stock,
            int stockMinimo) {
    }
}
