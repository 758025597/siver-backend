package com.refricentro.siver.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Dashboard de INVENTARIO: como esta el stock hoy y que hay que comprar.
 *
 * Solo cuenta productos ACTIVOS: un producto eliminado (desactivado) ya no
 * aparece. El periodo (desde - hasta) se usa para lo que "se movio": cuanto
 * se vendio de cada producto y cuantas unidades entraron o salieron.
 *
 * Estado de cada producto:
 *   AGOTADO         stock = 0
 *   STOCK_BAJO      stock entre 1 y el stock minimo
 *   SIN_MOVIMIENTO  tiene stock pero no se vendio nada en el periodo
 *   EN_STOCK        el resto
 *
 * sugeridoComprar: lo que falta para llegar al DOBLE del stock minimo
 * (un margen razonable para no volver a quedar en el minimo enseguida).
 * Solo se sugiere para productos agotados o con stock bajo.
 */
public record DashboardInventarioResponse(
        LocalDate desde,
        LocalDate hasta,
        long productosActivos,
        long unidadesDisponibles,
        long agotados,
        long stockBajo,
        long sinMovimiento,
        long enStock,
        BigDecimal valorInventario,
        long unidadesPorReponer,
        BigDecimal costoReposicion,
        long unidadesEntrada,
        long unidadesSalida,
        List<FilaInventario> productos) {

    public record FilaInventario(
            Integer idProducto,
            String codigo,
            String nombre,
            String categoria,
            Integer idProveedor,
            String proveedor,
            String telefonoProveedor,
            int stock,
            int stockMinimo,
            long vendidasPeriodo,
            BigDecimal precioCompra,
            BigDecimal valor,
            String estado,
            int sugeridoComprar) {
    }
}
