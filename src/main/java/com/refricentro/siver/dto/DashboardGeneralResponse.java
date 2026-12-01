package com.refricentro.siver.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Dashboard GENERAL: los indicadores del periodo elegido (desde - hasta).
 *
 * Cada indicador de ventas trae tambien su variacion contra el PERIODO
 * ANTERIOR de la misma duracion (por ejemplo, "ultimos 7 dias" se compara
 * con los 7 dias previos). La variacion llega en null si el periodo
 * anterior no tuvo datos (no se puede calcular un % sobre cero).
 *
 * Se adapta al rol: un TECNICO no recibe ventas (llegan en null y con listas
 * vacias) y un VENDEDOR no recibe ordenes de servicio.
 */
public record DashboardGeneralResponse(
        String rol,
        LocalDate desde,
        LocalDate hasta,

        // --- Ventas (ADMINISTRADOR y VENDEDOR) ---
        Long ventas,
        Long ventasAnuladas,
        BigDecimal montoVendido,
        BigDecimal ticketPromedio,
        Long unidadesVendidas,
        Long clientesAtendidos,
        BigDecimal variacionVentas,
        BigDecimal variacionMonto,
        BigDecimal variacionTicket,
        List<PuntoSerie> serie,
        List<Etiqueta> ventasPorMetodoPago,
        List<TopProducto> productosMasVendidos,

        // --- Ordenes de servicio (ADMINISTRADOR y TECNICO) ---
        Long ordenesIngresadas,
        Long ordenesFinalizadas,
        Long ordenesAbiertas,
        Long ordenesVencidas,
        List<Etiqueta> ordenesPorEstado,

        // --- Para todos ---
        Long clientesNuevos,
        Long productosStockBajo) {

    /** Un punto del grafico: un dia (o un mes, si el periodo es largo). */
    public record PuntoSerie(LocalDate fecha, long cantidad, BigDecimal monto) {
    }

    public record Etiqueta(String etiqueta, BigDecimal valor) {
    }

    public record TopProducto(String codigo, String nombre, long cantidad, BigDecimal monto) {
    }
}
