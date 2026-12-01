package com.refricentro.siver.service.impl;

import static com.refricentro.siver.security.Roles.ADMIN;
import static com.refricentro.siver.security.Roles.TECNICO;
import static com.refricentro.siver.security.Roles.VENDEDOR;

import com.refricentro.siver.dto.DashboardGeneralResponse;
import com.refricentro.siver.dto.DashboardGeneralResponse.Etiqueta;
import com.refricentro.siver.dto.DashboardGeneralResponse.PuntoSerie;
import com.refricentro.siver.dto.DashboardGeneralResponse.TopProducto;
import com.refricentro.siver.dto.DashboardInventarioResponse;
import com.refricentro.siver.dto.DashboardInventarioResponse.FilaInventario;
import com.refricentro.siver.dto.DashboardProductosResponse;
import com.refricentro.siver.dto.DashboardProductosResponse.FilaProducto;
import com.refricentro.siver.model.Venta;
import com.refricentro.siver.model.enums.TipoMovimiento;
import com.refricentro.siver.service.DashboardService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Calcula los tres dashboards con consultas JPQL de agregacion (COUNT, SUM,
 * GROUP BY): la base hace las cuentas y por la red viajan solo los totales.
 *
 * Reglas que se cumplen en los tres:
 *   - solo cuentan ventas EMITIDAS (una venta anulada no suma)
 *   - solo cuentan productos y clientes ACTIVOS (lo eliminado no aparece)
 *   - las fechas se mandan como parametros (:desde, :hasta), calculadas en
 *     Java con la zona de Lima
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardServiceImpl implements DashboardService {

    private static final Venta.EstadoVenta EMITIDA = Venta.EstadoVenta.EMITIDA;
    private static final Venta.EstadoVenta ANULADA = Venta.EstadoVenta.ANULADA;
    private static final BigDecimal CIEN = BigDecimal.valueOf(100);

    private final EntityManager em;

    // =====================================================================
    //  Periodo
    // =====================================================================

    /**
     * Un rango de dias [desde, hasta], ambos incluidos.
     * inicio() y fin() son los LocalDateTime que van a la consulta: fin() es
     * el comienzo del dia SIGUIENTE a 'hasta', y se compara con '<'.
     */
    private record Periodo(LocalDate desde, LocalDate hasta) {
        LocalDateTime inicio() {
            return desde.atStartOfDay();
        }

        LocalDateTime fin() {
            return hasta.plusDays(1).atStartOfDay();
        }

        long dias() {
            return ChronoUnit.DAYS.between(desde, hasta) + 1;
        }

        /** El periodo anterior de la misma duracion, para comparar. */
        Periodo anterior() {
            return new Periodo(desde.minusDays(dias()), desde.minusDays(1));
        }
    }

    private static Periodo validar(LocalDate desde, LocalDate hasta) {
        LocalDate hoy = LocalDate.now();
        LocalDate h = hasta == null ? hoy : hasta;
        LocalDate d = desde == null ? h : desde;
        if (h.isAfter(hoy)) {
            throw new IllegalArgumentException("La fecha 'hasta' no puede ser posterior a hoy.");
        }
        if (d.isAfter(h)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        if (ChronoUnit.DAYS.between(d, h) > 366) {
            throw new IllegalArgumentException("El periodo no puede ser mayor a un año.");
        }
        return new Periodo(d, h);
    }

    // =====================================================================
    //  1. Dashboard general
    // =====================================================================

    @Override
    public DashboardGeneralResponse general(String rol, LocalDate desde, LocalDate hasta) {
        Periodo p = validar(desde, hasta);
        boolean veVentas = ADMIN.equals(rol) || VENDEDOR.equals(rol);
        boolean veOrdenes = ADMIN.equals(rol) || TECNICO.equals(rol);

        Long ventas = null, anuladas = null, unidades = null, clientesAtendidos = null;
        BigDecimal monto = null, ticket = null, varVentas = null, varMonto = null, varTicket = null;
        List<PuntoSerie> serie = List.of();
        List<Etiqueta> porMetodo = List.of();
        List<TopProducto> top = List.of();
        if (veVentas) {
            Object[] actual = totalVentas(p, EMITIDA);
            Object[] previo = totalVentas(p.anterior(), EMITIDA);
            ventas = (Long) actual[0];
            monto = (BigDecimal) actual[1];
            ticket = promedio(monto, ventas);
            long ventasPrevias = (Long) previo[0];
            BigDecimal montoPrevio = (BigDecimal) previo[1];
            varVentas = variacion(BigDecimal.valueOf(ventas), BigDecimal.valueOf(ventasPrevias));
            varMonto = variacion(monto, montoPrevio);
            varTicket = variacion(ticket, promedio(montoPrevio, ventasPrevias));
            anuladas = (Long) totalVentas(p, ANULADA)[0];
            unidades = em.createQuery("""
                    SELECT COALESCE(SUM(d.cantidad), 0) FROM DetalleVenta d
                     WHERE d.venta.estado = :estado
                       AND d.venta.fechaVenta >= :desde AND d.venta.fechaVenta < :hasta
                    """, Long.class)
                    .setParameter("estado", EMITIDA)
                    .setParameter("desde", p.inicio())
                    .setParameter("hasta", p.fin())
                    .getSingleResult();
            clientesAtendidos = em.createQuery("""
                    SELECT COUNT(DISTINCT v.cliente) FROM Venta v
                     WHERE v.estado = :estado AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                    """, Long.class)
                    .setParameter("estado", EMITIDA)
                    .setParameter("desde", p.inicio())
                    .setParameter("hasta", p.fin())
                    .getSingleResult();
            serie = serie(p);
            porMetodo = ventasPorMetodo(p);
            top = masVendidos(p);
        }

        Long ingresadas = null, finalizadas = null, abiertas = null, vencidas = null;
        List<Etiqueta> porEstado = List.of();
        if (veOrdenes) {
            ingresadas = em.createQuery("""
                    SELECT COUNT(o) FROM OrdenServicio o
                     WHERE o.fechaIngreso >= :desde AND o.fechaIngreso < :hasta
                    """, Long.class)
                    .setParameter("desde", p.inicio())
                    .setParameter("hasta", p.fin())
                    .getSingleResult();
            finalizadas = em.createQuery("""
                    SELECT COUNT(o) FROM OrdenServicio o
                     WHERE o.estado.esFinal = true AND LOWER(o.estado.nombre) <> 'cancelado'
                       AND o.fechaEntregaReal >= :desde AND o.fechaEntregaReal < :hasta
                    """, Long.class)
                    .setParameter("desde", p.inicio())
                    .setParameter("hasta", p.fin())
                    .getSingleResult();
            abiertas = contar("SELECT COUNT(o) FROM OrdenServicio o WHERE o.estado.esFinal = false");
            vencidas = em.createQuery("""
                    SELECT COUNT(o) FROM OrdenServicio o
                     WHERE o.estado.esFinal = false AND o.fechaEntregaEstimada < :hoy
                    """, Long.class)
                    .setParameter("hoy", LocalDate.now())
                    .getSingleResult();
            porEstado = em.createQuery("""
                    SELECT e.nombre, COUNT(o) FROM OrdenServicio o JOIN o.estado e
                     GROUP BY e.nombre, e.ordenFlujo ORDER BY e.ordenFlujo
                    """, Object[].class).getResultList().stream()
                    .map(f -> new Etiqueta((String) f[0], BigDecimal.valueOf((Long) f[1])))
                    .toList();
        }

        Long clientesNuevos = em.createQuery("""
                SELECT COUNT(c) FROM Cliente c
                 WHERE c.activo = true AND c.fechaRegistro >= :desde AND c.fechaRegistro < :hasta
                """, Long.class)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getSingleResult();

        return new DashboardGeneralResponse(
                rol, p.desde(), p.hasta(),
                ventas, anuladas, monto, ticket, unidades, clientesAtendidos,
                varVentas, varMonto, varTicket, serie, porMetodo, top,
                ingresadas, finalizadas, abiertas, vencidas, porEstado,
                clientesNuevos,
                contar("SELECT COUNT(p) FROM Producto p WHERE p.activo = true AND p.stock <= p.stockMinimo"));
    }

    /** [cantidad, monto] de las ventas en ese estado dentro del periodo. */
    private Object[] totalVentas(Periodo p, Venta.EstadoVenta estado) {
        return em.createQuery("""
                SELECT COUNT(v), COALESCE(SUM(v.total), 0) FROM Venta v
                 WHERE v.estado = :estado AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                """, Object[].class)
                .setParameter("estado", estado)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getSingleResult();
    }

    /**
     * Ventas por dia, incluidos los dias sin ventas (en 0). Si el periodo
     * pasa de 31 dias se agrupa por mes, para que el grafico no tenga cientos
     * de barras. Se agrupa en Java: asi no se depende de funciones de fecha
     * propias de un motor de base de datos.
     */
    private List<PuntoSerie> serie(Periodo p) {
        boolean porMes = p.dias() > 31;
        List<Object[]> filas = em.createQuery("""
                SELECT v.fechaVenta, v.total FROM Venta v
                 WHERE v.estado = :estado AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                """, Object[].class)
                .setParameter("estado", EMITIDA)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getResultList();

        Map<LocalDate, long[]> cantidades = new HashMap<>();
        Map<LocalDate, BigDecimal> montos = new HashMap<>();
        for (Object[] f : filas) {
            LocalDate dia = ((LocalDateTime) f[0]).toLocalDate();
            LocalDate clave = porMes ? dia.withDayOfMonth(1) : dia;
            cantidades.computeIfAbsent(clave, k -> new long[1])[0]++;
            montos.merge(clave, (BigDecimal) f[1], BigDecimal::add);
        }

        TreeMap<LocalDate, PuntoSerie> puntos = new TreeMap<>();
        LocalDate d = porMes ? p.desde().withDayOfMonth(1) : p.desde();
        while (!d.isAfter(p.hasta())) {
            puntos.put(d, new PuntoSerie(d,
                    cantidades.getOrDefault(d, new long[1])[0],
                    montos.getOrDefault(d, BigDecimal.ZERO)));
            d = porMes ? d.plusMonths(1) : d.plusDays(1);
        }
        return new ArrayList<>(puntos.values());
    }

    private List<Etiqueta> ventasPorMetodo(Periodo p) {
        return em.createQuery("""
                SELECT v.metodoPago, SUM(v.total) FROM Venta v
                 WHERE v.estado = :estado AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                 GROUP BY v.metodoPago ORDER BY SUM(v.total) DESC
                """, Object[].class)
                .setParameter("estado", EMITIDA)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getResultList().stream()
                .map(f -> new Etiqueta(String.valueOf(f[0]), (BigDecimal) f[1]))
                .toList();
    }

    private List<TopProducto> masVendidos(Periodo p) {
        return em.createQuery("""
                SELECT pr.codigo, pr.nombre, SUM(d.cantidad), SUM(d.subtotal)
                  FROM DetalleVenta d JOIN d.venta v JOIN d.producto pr
                 WHERE v.estado = :estado AND pr.activo = true
                   AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                 GROUP BY pr.idProducto, pr.codigo, pr.nombre
                 ORDER BY SUM(d.cantidad) DESC
                """, Object[].class)
                .setParameter("estado", EMITIDA)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .setMaxResults(5)
                .getResultList().stream()
                .map(f -> new TopProducto((String) f[0], (String) f[1],
                        ((Number) f[2]).longValue(), (BigDecimal) f[3]))
                .toList();
    }

    // =====================================================================
    //  2. Dashboard de inventario
    // =====================================================================

    @Override
    public DashboardInventarioResponse inventario(LocalDate desde, LocalDate hasta) {
        Periodo p = validar(desde, hasta);
        Map<Integer, Long> vendidas = unidadesVendidasPorProducto(p);

        List<FilaInventario> filas = em.createQuery("""
                SELECT pr.idProducto, pr.codigo, pr.nombre, c.nombre,
                       pv.idProveedor, pv.razonSocial, pv.telefono,
                       pr.stock, pr.stockMinimo, pr.precioCompra
                  FROM Producto pr JOIN pr.categoria c LEFT JOIN pr.proveedor pv
                 WHERE pr.activo = true
                """, Object[].class)
                .getResultList().stream()
                .map(f -> filaInventario(f, vendidas.getOrDefault((Integer) f[0], 0L)))
                .sorted(Comparator.comparingInt((FilaInventario f) -> prioridad(f.estado()))
                        .thenComparing(FilaInventario::nombre))
                .toList();

        Map<TipoMovimiento, Long> movimientos = new HashMap<>();
        em.createQuery("""
                SELECT m.tipoMovimiento, SUM(m.cantidad) FROM MovimientoInventario m
                 WHERE m.producto.activo = true
                   AND m.fechaMovimiento >= :desde AND m.fechaMovimiento < :hasta
                 GROUP BY m.tipoMovimiento
                """, Object[].class)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getResultList()
                .forEach(f -> movimientos.put((TipoMovimiento) f[0], ((Number) f[1]).longValue()));

        return new DashboardInventarioResponse(
                p.desde(), p.hasta(),
                filas.size(),
                filas.stream().mapToLong(FilaInventario::stock).sum(),
                contarEstado(filas, "AGOTADO"),
                contarEstado(filas, "STOCK_BAJO"),
                contarEstado(filas, "SIN_MOVIMIENTO"),
                contarEstado(filas, "EN_STOCK"),
                filas.stream().map(FilaInventario::valor).reduce(BigDecimal.ZERO, BigDecimal::add),
                filas.stream().mapToLong(FilaInventario::sugeridoComprar).sum(),
                filas.stream()
                        .map(f -> f.precioCompra().multiply(BigDecimal.valueOf(f.sugeridoComprar())))
                        .reduce(BigDecimal.ZERO, BigDecimal::add),
                movimientos.getOrDefault(TipoMovimiento.ENTRADA, 0L),
                movimientos.getOrDefault(TipoMovimiento.SALIDA, 0L),
                filas);
    }

    private static FilaInventario filaInventario(Object[] f, long vendidasPeriodo) {
        int stock = (Integer) f[7];
        int minimo = (Integer) f[8];
        BigDecimal precioCompra = (BigDecimal) f[9];
        String estado;
        if (stock == 0) {
            estado = "AGOTADO";
        } else if (stock <= minimo) {
            estado = "STOCK_BAJO";
        } else if (vendidasPeriodo == 0) {
            estado = "SIN_MOVIMIENTO";
        } else {
            estado = "EN_STOCK";
        }
        // Reponer hasta el doble del minimo (al menos 1 unidad si esta agotado).
        int sugerido = stock <= minimo ? Math.max(2 * minimo - stock, 1) : 0;
        return new FilaInventario(
                (Integer) f[0], (String) f[1], (String) f[2], (String) f[3],
                (Integer) f[4], (String) f[5], (String) f[6],
                stock, minimo, vendidasPeriodo, precioCompra,
                precioCompra.multiply(BigDecimal.valueOf(stock)),
                estado, sugerido);
    }

    /** Orden de la tabla: primero lo urgente (agotados), al final lo que esta bien. */
    private static int prioridad(String estado) {
        return switch (estado) {
            case "AGOTADO" -> 0;
            case "STOCK_BAJO" -> 1;
            case "SIN_MOVIMIENTO" -> 2;
            default -> 3;
        };
    }

    private static long contarEstado(List<FilaInventario> filas, String estado) {
        return filas.stream().filter(f -> f.estado().equals(estado)).count();
    }

    /** idProducto -> unidades vendidas en el periodo (solo ventas emitidas). */
    private Map<Integer, Long> unidadesVendidasPorProducto(Periodo p) {
        Map<Integer, Long> mapa = new HashMap<>();
        em.createQuery("""
                SELECT d.producto.idProducto, SUM(d.cantidad) FROM DetalleVenta d
                 WHERE d.venta.estado = :estado
                   AND d.venta.fechaVenta >= :desde AND d.venta.fechaVenta < :hasta
                 GROUP BY d.producto.idProducto
                """, Object[].class)
                .setParameter("estado", EMITIDA)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getResultList()
                .forEach(f -> mapa.put((Integer) f[0], ((Number) f[1]).longValue()));
        return mapa;
    }

    // =====================================================================
    //  3. Dashboard por producto
    // =====================================================================

    @Override
    public DashboardProductosResponse productos(LocalDate desde, LocalDate hasta) {
        Periodo p = validar(desde, hasta);
        List<Object[]> filas = em.createQuery("""
                SELECT pr.idProducto, pr.codigo, pr.nombre, c.nombre,
                       COUNT(DISTINCT v.idVenta), SUM(d.cantidad), SUM(d.subtotal),
                       pr.precioCompra, pr.stock, pr.stockMinimo
                  FROM DetalleVenta d JOIN d.venta v JOIN d.producto pr JOIN pr.categoria c
                 WHERE v.estado = :estado AND pr.activo = true
                   AND v.fechaVenta >= :desde AND v.fechaVenta < :hasta
                 GROUP BY pr.idProducto, pr.codigo, pr.nombre, c.nombre,
                          pr.precioCompra, pr.stock, pr.stockMinimo
                 ORDER BY SUM(d.cantidad) DESC, SUM(d.subtotal) DESC
                """, Object[].class)
                .setParameter("estado", EMITIDA)
                .setParameter("desde", p.inicio())
                .setParameter("hasta", p.fin())
                .getResultList();

        BigDecimal ingresosTotales = filas.stream()
                .map(f -> (BigDecimal) f[6]).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<FilaProducto> productos = filas.stream().map(f -> {
            long unidades = ((Number) f[5]).longValue();
            BigDecimal ingresos = (BigDecimal) f[6];
            BigDecimal ganancia = ingresos.subtract(((BigDecimal) f[7]).multiply(BigDecimal.valueOf(unidades)));
            return new FilaProducto(
                    (Integer) f[0], (String) f[1], (String) f[2], (String) f[3],
                    ((Number) f[4]).longValue(), unidades, ingresos, ganancia,
                    porcentaje(ganancia, ingresos), porcentaje(ingresos, ingresosTotales),
                    (Integer) f[8], (Integer) f[9]);
        }).toList();

        BigDecimal gananciaTotal = productos.stream()
                .map(FilaProducto::ganancia).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new DashboardProductosResponse(
                p.desde(), p.hasta(),
                (Long) totalVentas(p, EMITIDA)[0],
                productos.stream().mapToLong(FilaProducto::unidades).sum(),
                productos.size(),
                ingresosTotales,
                gananciaTotal,
                porcentaje(gananciaTotal, ingresosTotales),
                productos.stream().filter(f -> f.stock() <= f.stockMinimo()).count(),
                productos);
    }

    // =====================================================================
    //  Ayudas
    // =====================================================================

    private Long contar(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private static BigDecimal promedio(BigDecimal monto, long cantidad) {
        return cantidad == 0 ? BigDecimal.ZERO
                : monto.divide(BigDecimal.valueOf(cantidad), 2, RoundingMode.HALF_UP);
    }

    /** parte / total * 100, con un decimal. 0 si el total es 0. */
    private static BigDecimal porcentaje(BigDecimal parte, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO
                : parte.multiply(CIEN).divide(total, 1, RoundingMode.HALF_UP);
    }

    /** % de cambio contra el periodo anterior; null si el anterior fue 0. */
    private static BigDecimal variacion(BigDecimal actual, BigDecimal anterior) {
        return anterior.signum() == 0 ? null
                : actual.subtract(anterior).multiply(CIEN).divide(anterior, 1, RoundingMode.HALF_UP);
    }
}
