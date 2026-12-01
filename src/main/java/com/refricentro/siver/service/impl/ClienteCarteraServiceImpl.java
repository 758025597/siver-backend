package com.refricentro.siver.service.impl;

import com.refricentro.siver.dto.ClienteCarteraResponse.Fila;
import com.refricentro.siver.dto.ClienteCarteraResponse.Historial;
import com.refricentro.siver.dto.ClienteCarteraResponse.OrdenCorta;
import com.refricentro.siver.dto.ClienteCarteraResponse.Resumen;
import com.refricentro.siver.dto.ClienteCarteraResponse.VentaCorta;
import com.refricentro.siver.dto.PaginaResponse;
import com.refricentro.siver.exception.RecursoNoEncontradoException;
import com.refricentro.siver.model.Cliente;
import com.refricentro.siver.model.OrdenServicio;
import com.refricentro.siver.model.Venta;
import com.refricentro.siver.service.ClienteCarteraService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Arma la cartera con tres consultas JPQL agrupadas (sin una consulta por
 * cliente):
 *   1. los clientes que cumplen el texto, tipo y estado
 *   2. por cliente: cantidad de ventas EMITIDAS, total y ultima fecha
 *   3. por cliente: cantidad de ordenes y cuantas siguen abiertas
 * Con eso se filtra por segmento, se ordena y se corta la pagina.
 * Las ventas anuladas no cuentan como compras.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClienteCarteraServiceImpl implements ClienteCarteraService {

    /** Un cliente "no vuelve" si su ultima compra fue hace mas de estos dias. */
    private static final int DIAS_SIN_VOLVER = 90;
    private static final int MAX_HISTORIAL = 10;

    private final EntityManager em;

    /** Compras de un cliente (solo ventas emitidas). */
    private record Compras(long cantidad, BigDecimal total, LocalDateTime primera, LocalDateTime ultima) {
        static final Compras NINGUNA = new Compras(0, BigDecimal.ZERO, null, null);
    }

    private record Ordenes(long cantidad, long abiertas) {
        static final Ordenes NINGUNA = new Ordenes(0, 0);
    }

    // ------------------------------------------------------------------ cartera

    @Override
    public PaginaResponse<Fila> cartera(String buscar, String tipoDocumento, String estado, String segmento,
                                        String orden, int page, int size) {
        String texto = buscar == null ? "" : buscar.trim().toLowerCase();
        String tipo = tipoDocumento == null || tipoDocumento.isBlank() ? "" : tipoDocumento.trim().toUpperCase();
        String est = estado == null || estado.isBlank() ? "ACTIVOS" : estado.trim().toUpperCase();

        List<Cliente> clientes = em.createQuery("""
                SELECT c FROM Cliente c
                 WHERE (:tipo = '' OR c.tipoDocumento = :tipo)
                   AND (:estado = 'TODOS' OR c.activo = :activo)
                   AND (:texto = ''
                        OR LOWER(c.nombres) LIKE CONCAT('%', :texto, '%')
                        OR c.numeroDocumento LIKE CONCAT('%', :texto, '%')
                        OR LOWER(COALESCE(c.correo, '')) LIKE CONCAT('%', :texto, '%')
                        OR COALESCE(c.telefono, '') LIKE CONCAT('%', :texto, '%'))
                """, Cliente.class)
                .setParameter("tipo", tipo)
                .setParameter("estado", est)
                .setParameter("activo", !"INACTIVOS".equals(est))
                .setParameter("texto", texto)
                .getResultList();

        Map<Integer, Compras> compras = comprasPorCliente();
        Map<Integer, Ordenes> ordenes = ordenesPorCliente();

        List<Fila> filas = clientes.stream()
                .map(c -> fila(c, compras.getOrDefault(c.getIdCliente(), Compras.NINGUNA),
                        ordenes.getOrDefault(c.getIdCliente(), Ordenes.NINGUNA)))
                .filter(f -> cumpleSegmento(f, segmento))
                .sorted(comparador(orden))
                .toList();

        int tamano = Math.max(1, Math.min(size, 50));
        int desde = Math.min(Math.max(page, 0) * tamano, filas.size());
        int hasta = Math.min(desde + tamano, filas.size());
        return PaginaResponse.de(new PageImpl<>(filas.subList(desde, hasta),
                PageRequest.of(Math.max(page, 0), tamano), filas.size()), f -> f);
    }

    @Override
    public Resumen resumen() {
        Map<Integer, Compras> compras = comprasPorCliente();
        List<Cliente> todos = em.createQuery("SELECT c FROM Cliente c", Cliente.class).getResultList();
        LocalDateTime inicioMes = LocalDate.now().withDayOfMonth(1).atStartOfDay();
        LocalDateTime limite = LocalDateTime.now().minusDays(DIAS_SIN_VOLVER);

        long activos = 0, inactivos = 0, nuevos = 0, frecuentes = 0, sinVolver = 0, sinCompras = 0;
        for (Cliente c : todos) {
            if (!Boolean.TRUE.equals(c.getActivo())) {
                inactivos++;
                continue;
            }
            activos++;
            Compras k = compras.getOrDefault(c.getIdCliente(), Compras.NINGUNA);
            if (c.getFechaRegistro() != null && !c.getFechaRegistro().isBefore(inicioMes)) nuevos++;
            if (k.cantidad() >= 2) frecuentes++;
            if (k.cantidad() == 0) sinCompras++;
            else if (k.ultima().isBefore(limite)) sinVolver++;
        }
        return new Resumen(activos, inactivos, nuevos, frecuentes, sinVolver, sinCompras);
    }

    // ---------------------------------------------------------------- historial

    @Override
    public Historial historial(Integer idCliente) {
        if (em.find(Cliente.class, idCliente) == null) {
            throw new RecursoNoEncontradoException("Cliente", idCliente);
        }
        List<VentaCorta> ventas = em.createQuery("""
                SELECT v FROM Venta v WHERE v.cliente.idCliente = :id ORDER BY v.fechaVenta DESC
                """, Venta.class)
                .setParameter("id", idCliente)
                .setMaxResults(MAX_HISTORIAL)
                .getResultList().stream()
                .map(v -> new VentaCorta(v.getIdVenta(), v.getTipoComprobante().name(), v.getNumeroComprobante(),
                        v.getFechaVenta(), v.getMetodoPago().name(), v.getTotal(), v.getEstado().name()))
                .toList();

        List<OrdenCorta> ordenes = em.createQuery("""
                SELECT o FROM OrdenServicio o JOIN FETCH o.estado
                 WHERE o.cliente.idCliente = :id ORDER BY o.fechaIngreso DESC
                """, OrdenServicio.class)
                .setParameter("id", idCliente)
                .setMaxResults(MAX_HISTORIAL)
                .getResultList().stream()
                .map(o -> new OrdenCorta(o.getIdOrden(), o.getNumeroOrden(), o.getEquipo(),
                        o.getEstado().getNombre(), Boolean.TRUE.equals(o.getEstado().getEsFinal()),
                        o.getFechaIngreso(), o.getFechaEntregaEstimada(),
                        o.getCostoFinal() != null ? o.getCostoFinal() : o.getCostoEstimado()))
                .toList();

        Compras k = comprasPorCliente().getOrDefault(idCliente, Compras.NINGUNA);
        BigDecimal ticket = k.cantidad() == 0 ? BigDecimal.ZERO
                : k.total().divide(BigDecimal.valueOf(k.cantidad()), 2, RoundingMode.HALF_UP);
        return new Historial(k.cantidad(), k.total(), ticket, k.primera(), k.ultima(), ventas, ordenes);
    }

    @Override
    @Transactional
    public void activar(Integer idCliente) {
        Cliente c = em.find(Cliente.class, idCliente);
        if (c == null) {
            throw new RecursoNoEncontradoException("Cliente", idCliente);
        }
        c.setActivo(true);
    }

    // ------------------------------------------------------------------ apoyo

    private Map<Integer, Compras> comprasPorCliente() {
        Map<Integer, Compras> mapa = new HashMap<>();
        em.createQuery("""
                SELECT v.cliente.idCliente, COUNT(v), SUM(v.total), MIN(v.fechaVenta), MAX(v.fechaVenta)
                  FROM Venta v WHERE v.estado = :emitida
                 GROUP BY v.cliente.idCliente
                """, Object[].class)
                .setParameter("emitida", Venta.EstadoVenta.EMITIDA)
                .getResultList()
                .forEach(f -> mapa.put((Integer) f[0], new Compras(((Number) f[1]).longValue(),
                        (BigDecimal) f[2], (LocalDateTime) f[3], (LocalDateTime) f[4])));
        return mapa;
    }

    private Map<Integer, Ordenes> ordenesPorCliente() {
        Map<Integer, Ordenes> mapa = new HashMap<>();
        em.createQuery("""
                SELECT o.cliente.idCliente, COUNT(o), SUM(CASE WHEN e.esFinal = false THEN 1 ELSE 0 END)
                  FROM OrdenServicio o JOIN o.estado e
                 GROUP BY o.cliente.idCliente
                """, Object[].class)
                .getResultList()
                .forEach(f -> mapa.put((Integer) f[0],
                        new Ordenes(((Number) f[1]).longValue(), ((Number) f[2]).longValue())));
        return mapa;
    }

    private static Fila fila(Cliente c, Compras k, Ordenes o) {
        return new Fila(c.getIdCliente(), c.getTipoDocumento(), c.getNumeroDocumento(), c.getNombres(),
                c.getTelefono(), c.getCorreo(), c.getDireccion(), c.getActivo(), c.getFechaRegistro(),
                k.cantidad(), k.total(), k.ultima(), o.cantidad(), o.abiertas());
    }

    private static boolean cumpleSegmento(Fila f, String segmento) {
        String s = segmento == null ? "TODOS" : segmento.trim().toUpperCase();
        return switch (s) {
            case "NUEVOS" -> f.fechaRegistro() != null
                    && !f.fechaRegistro().isBefore(LocalDate.now().withDayOfMonth(1).atStartOfDay());
            case "FRECUENTES" -> f.compras() >= 2;
            case "SIN_VOLVER" -> f.compras() > 0
                    && f.ultimaCompra().isBefore(LocalDateTime.now().minusDays(DIAS_SIN_VOLVER));
            case "SIN_COMPRAS" -> f.compras() == 0;
            case "TODOS", "" -> true;
            default -> throw new IllegalArgumentException("Segmento no valido: " + segmento);
        };
    }

    private static Comparator<Fila> comparador(String orden) {
        Comparator<Fila> porNombre = Comparator.comparing(Fila::nombres, String.CASE_INSENSITIVE_ORDER);
        Comparator<LocalDateTime> fechaDesc = Comparator.nullsLast(Comparator.reverseOrder());
        String o = orden == null ? "RECIENTES" : orden.trim().toUpperCase();
        return switch (o) {
            case "COMPRAS" -> Comparator.comparingLong(Fila::compras).reversed()
                    .thenComparing(Fila::totalComprado, Comparator.reverseOrder()).thenComparing(porNombre);
            case "MONTO" -> Comparator.comparing(Fila::totalComprado, Comparator.reverseOrder()).thenComparing(porNombre);
            case "ULTIMA" -> Comparator.comparing(Fila::ultimaCompra, fechaDesc).thenComparing(porNombre);
            case "NOMBRE" -> porNombre;
            case "RECIENTES", "" -> Comparator.comparing(Fila::fechaRegistro, fechaDesc)
                    .thenComparing(Fila::idCliente, Comparator.reverseOrder());
            default -> throw new IllegalArgumentException("Orden no valido: " + orden);
        };
    }
}
