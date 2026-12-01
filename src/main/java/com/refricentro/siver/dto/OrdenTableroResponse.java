package com.refricentro.siver.dto;

/** Respuestas extra de la pantalla Ordenes de servicio. */
public final class OrdenTableroResponse {

    private OrdenTableroResponse() {
    }

    /**
     * Tarjetas de arriba (si quien consulta es TECNICO, solo cuentan sus ordenes).
     *
     *   enCurso          no estan en un estado final
     *   vencidas         en curso y con la entrega estimada ya pasada
     *   listas           en el ultimo paso antes de entregar ("Reparado")
     *   entregadasMes    cerradas como entregadas este mes
     *   canceladasMes    canceladas este mes
     */
    public record Resumen(long enCurso, long vencidas, long listas, long entregadasMes, long canceladasMes) {
    }

    /** Body de PATCH /{id}/cancelar. */
    public record Cancelacion(String motivo) {
    }
}
