package com.refricentro.siver.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Respuestas de la "cartera de clientes" (pantalla Clientes).
 *
 *   Resumen    las tarjetas de arriba
 *   Fila       un cliente de la tabla con lo que compro y sus ordenes
 *   Historial  lo que se ve al abrir un cliente: ultimas ventas y ordenes
 */
public final class ClienteCarteraResponse {

    private ClienteCarteraResponse() {
    }

    public record Resumen(
            long activos,
            long inactivos,
            long nuevosMes,
            long frecuentes,
            long sinVolver,
            long sinCompras) {
    }

    public record Fila(
            Integer idCliente,
            String tipoDocumento,
            String numeroDocumento,
            String nombres,
            String telefono,
            String correo,
            String direccion,
            Boolean activo,
            LocalDateTime fechaRegistro,
            long compras,
            BigDecimal totalComprado,
            LocalDateTime ultimaCompra,
            long ordenes,
            long ordenesAbiertas) {
    }

    public record VentaCorta(
            Integer id,
            String tipoComprobante,
            String numeroComprobante,
            LocalDateTime fecha,
            String metodoPago,
            BigDecimal total,
            String estado) {
    }

    public record OrdenCorta(
            Integer id,
            String numeroOrden,
            String equipo,
            String estado,
            boolean finalizada,
            LocalDateTime fechaIngreso,
            LocalDate fechaEntregaEstimada,
            BigDecimal costo) {
    }

    public record Historial(
            long compras,
            BigDecimal totalComprado,
            BigDecimal ticketPromedio,
            LocalDateTime primeraCompra,
            LocalDateTime ultimaCompra,
            List<VentaCorta> ventas,
            List<OrdenCorta> ordenes) {
    }
}
