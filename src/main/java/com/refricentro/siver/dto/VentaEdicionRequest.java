package com.refricentro.siver.dto;

import com.refricentro.siver.model.Venta;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Lo unico que se puede corregir de una venta ya emitida (PATCH /api/ventas/{id}).
 *
 * Productos, montos, cliente y numero NO estan aqui: en un comprobante emitido
 * no se cambian (SUNAT). Para corregirlos se anula y se emite uno nuevo.
 */
@Schema(description = "Datos editables de una venta emitida")
public record VentaEdicionRequest(
        @Schema(example = "YAPE")
        @NotNull(message = "El metodo de pago es obligatorio")
        Venta.MetodoPago metodoPago,

        @Schema(example = "Pago confirmado por Yape")
        @Size(max = 300, message = "La observacion admite como maximo 300 caracteres")
        String observacion) {
}
