package com.refricentro.siver.service.impl;

import com.refricentro.siver.model.MovimientoInventario;
import com.refricentro.siver.model.Producto;
import com.refricentro.siver.model.Usuario;
import com.refricentro.siver.model.enums.TipoMovimiento;
import com.refricentro.siver.repository.MovimientoInventarioRepository;
import com.refricentro.siver.security.Roles;
import com.refricentro.siver.security.UsuarioActual;
import com.refricentro.siver.service.NotificacionService;
import jakarta.persistence.LockModeType;
import java.util.stream.Collectors;

import com.refricentro.siver.exception.RecursoNoEncontradoException;
import com.refricentro.siver.model.DetalleVenta;
import com.refricentro.siver.model.Venta;
import com.refricentro.siver.repository.DetalleVentaRepository;
import com.refricentro.siver.repository.VentaRepository;
import com.refricentro.siver.service.VentaService;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logica de las ventas.
 *
 * No hereda de ServicioGenerico ni de ServicioSoftDelete: esas clases traen
 * actualizar() y eliminar(), y una venta no se edita ni se borra.
 *
 * Buena parte del trabajo lo hacen los triggers de PostgreSQL, no este codigo:
 *
 *   trg_venta_before_insert
 *       solo permite FACTURA si el cliente tiene RUC
 *
 *   trg_detalle_venta_before_insert
 *       rechaza productos inactivos, verifica que haya stock suficiente
 *       y calcula subtotal = (cantidad * precio_unitario) - descuento
 *
 *   trg_detalle_venta_after_insert
 *       descuenta el stock del producto, escribe la fila en
 *       movimiento_inventario y RECALCULA subtotal, igv y total de la
 *       cabecera con IGV del 18%
 */
@Service
public class VentaServiceImpl implements VentaService {

    private final VentaRepository ventaRepository;
    private final DetalleVentaRepository detalleVentaRepository;
    private final MovimientoInventarioRepository movimientoRepository;
    private final NotificacionService notificacionService;
    private final UsuarioActual usuarioActual;
    private final EntityManager em;

    public VentaServiceImpl(VentaRepository ventaRepository,
                            DetalleVentaRepository detalleVentaRepository,
                            MovimientoInventarioRepository movimientoRepository,
                            NotificacionService notificacionService,
                            UsuarioActual usuarioActual,
                            EntityManager em) {
        this.ventaRepository = ventaRepository;
        this.detalleVentaRepository = detalleVentaRepository;
        this.movimientoRepository = movimientoRepository;
        this.notificacionService = notificacionService;
        this.usuarioActual = usuarioActual;
        this.em = em;
    }

    /**
     * Registra la venta completa en una sola transaccion.
     *
     * El flush() y el refresh() del final NO son adorno:
     *
     * Hibernate junta los INSERT y los manda al final de la transaccion. Sin
     * el flush(), los triggers todavia no habrian corrido. Y aunque corran,
     * los totales los calcula PostgreSQL por dentro: el objeto Venta que tenemos
     * en memoria sigue con subtotal, igv y total en 0.00.
     *
     * El refresh() vuelve a leer la fila desde la base, ya con los montos
     * calculados. Sin el, la API devolveria una venta con total 0.00 aunque
     * en la base estuviera correcta.
     *
     * ROLLBACK: cabecera, lineas, descuento de stock y bitacora van en UNA
     * sola transaccion. Si una linea falla (por ejemplo el trigger lanza
     * 'Stock insuficiente' en la segunda linea), se deshace todo; no queda la
     * cabecera suelta, ni el stock descontado de la primera linea, ni su
     * movimiento de inventario. Lo comprueba VentaRollbackTest contra PostgreSQL.
     *
     * Por defecto @Transactional solo hace rollback con excepciones NO
     * verificadas (RuntimeException y Error). rollbackFor = Exception.class
     * lo extiende a las verificadas, para que ninguna deje datos a medias.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Venta registrar(Venta venta, List<DetalleVenta> detalles) {
        // Las lineas se guardan UNA por UNA abajo, ya enlazadas a la cabecera.
        // Si la lista de la entidad trajera algo (ModelMapper, segun la version
        // de Java, copia ahi las lineas del request aunque se le pida omitirlas),
        // el cascade = ALL de Venta.detalles intentaria insertar esas copias
        // incompletas -sin venta, producto ni subtotal- y la venta fallaria con
        // "Column 'id_venta' cannot be null". Por eso se vacia antes de guardar.
        venta.getDetalles().clear();

        Venta guardada = ventaRepository.save(venta);

        for (DetalleVenta detalle : detalles) {
            detalle.setVenta(guardada);
            // El precio es SIEMPRE el precio de venta del producto: no se
            // confia en el que manda el navegador. Lo variable es el descuento.
            Integer idProducto = detalle.getProducto().getIdProducto();
            Producto producto = em.find(Producto.class, idProducto);
            if (producto == null) {
                throw new RecursoNoEncontradoException("Producto", idProducto);
            }
            detalle.setPrecioUnitario(producto.getPrecioVenta());
            // El subtotal lo calcula el trigger: aqui se manda en cero.
            detalleVentaRepository.save(detalle);
        }

        em.flush();             // ejecuta los INSERT y dispara los triggers
        em.refresh(guardada);   // relee los totales que calculo PostgreSQL

        // Si algun producto quedo en su stock minimo, avisa (campanita y correo).
        notificacionService.verificarStockBajo(detalles.stream()
                .map(d -> d.getProducto().getIdProducto())
                .collect(Collectors.toSet()));
        return guardada;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Venta> listar() {
        return ventaRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Venta> listarPaginado(String filtro, Venta.TipoComprobante tipo, Venta.EstadoVenta estado,
                                      Pageable pageable) {
        return ventaRepository.buscar(filtro == null ? "" : filtro.trim(), tipo, estado, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Venta buscarPorId(Integer id) {
        return ventaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("Venta", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DetalleVenta> listarDetalles(Integer idVenta) {
        buscarPorId(idVenta); // valida que la venta exista, si no da 404
        return detalleVentaRepository.findByVenta_IdVenta(idVenta);
    }

    /**
     * ANULAR es el "borrado" de una venta: la fila se queda, cambia el estado.
     *
     * Ademas DEVUELVE EL STOCK: por cada linea de la venta suma la cantidad al
     * producto y deja una ENTRADA en el kardex ("Anulacion de BOLETA B001-25").
     * La base no tiene un trigger para esto, por eso se hace aqui.
     *
     * Todo va en una transaccion: si falla una linea, no se anula nada.
     * Cada producto se lee con bloqueo (PESSIMISTIC_WRITE = SELECT ... FOR
     * UPDATE) para que una venta simultanea no lea el stock a medio cambiar.
     */
    /**
     * Solo cambia lo que no altera el comprobante: como se pago y la nota.
     * Productos, montos y cliente quedan como se emitieron.
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Venta editar(Integer id, Venta.MetodoPago metodoPago, String observacion) {
        Venta venta = buscarPorId(id);
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new IllegalArgumentException("Una venta anulada no se puede editar.");
        }
        venta.setMetodoPago(metodoPago);
        venta.setObservacion(observacion == null || observacion.isBlank() ? null : observacion.trim());
        return ventaRepository.save(venta);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Venta anular(Integer id) {
        Venta venta = buscarPorId(id);
        if (venta.getEstado() == Venta.EstadoVenta.ANULADA) {
            throw new IllegalArgumentException("La venta ya esta anulada.");
        }

        Usuario quien = usuarioActual.obtener().orElse(null);
        String comprobante = venta.getTipoComprobante() + " " + venta.getNumeroComprobante();

        for (DetalleVenta detalle : detalleVentaRepository.findByVenta_IdVenta(id)) {
            Producto producto = em.find(Producto.class, detalle.getProducto().getIdProducto());
            em.refresh(producto, LockModeType.PESSIMISTIC_WRITE);

            int anterior = producto.getStock();
            int nuevo = anterior + detalle.getCantidad();
            producto.setStock(nuevo);

            MovimientoInventario mov = new MovimientoInventario();
            mov.setProducto(producto);
            mov.setUsuario(quien);
            mov.setVenta(venta);
            mov.setTipoMovimiento(TipoMovimiento.ENTRADA);
            mov.setCantidad(detalle.getCantidad());
            mov.setStockAnterior(anterior);
            mov.setStockNuevo(nuevo);
            mov.setMotivo("Anulacion de " + comprobante);
            movimientoRepository.save(mov);
        }

        venta.setEstado(Venta.EstadoVenta.ANULADA);
        Venta anulada = ventaRepository.save(venta);

        notificacionService.notificar("VENTA_ANULADA", "Venta anulada",
                "Se anulo %s por S/ %s. El stock de sus productos fue devuelto."
                        .formatted(comprobante, venta.getTotal()),
                "/pages/ventas/" + id, "venta:" + id, Roles.ADMIN, Roles.VENDEDOR);
        return anulada;
    }
}
