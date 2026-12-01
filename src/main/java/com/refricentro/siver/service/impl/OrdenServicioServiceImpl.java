package com.refricentro.siver.service.impl;

import com.refricentro.siver.dto.OrdenTableroResponse;
import com.refricentro.siver.model.Usuario;
import com.refricentro.siver.security.Roles;
import com.refricentro.siver.security.UsuarioActual;
import com.refricentro.siver.service.NotificacionService;

import com.refricentro.siver.exception.RecursoNoEncontradoException;
import com.refricentro.siver.model.EstadoOrden;
import com.refricentro.siver.model.OrdenServicio;
import com.refricentro.siver.repository.EstadoOrdenRepository;
import com.refricentro.siver.repository.IGenericRepository;
import com.refricentro.siver.repository.OrdenServicioRepository;
import com.refricentro.siver.service.OrdenServicioService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrdenServicioServiceImpl
        extends ServicioGenerico<OrdenServicio, Integer>
        implements OrdenServicioService {

    private static final String ESTADO_CANCELADO = "Cancelado";
    /** La entrega estimada no puede pasar de este plazo desde el ingreso. */
    private static final int MESES_MAXIMOS_ENTREGA = 6;

    private final OrdenServicioRepository ordenServicioRepository;
    private final EstadoOrdenRepository estadoOrdenRepository;
    private final NotificacionService notificacionService;
    private final UsuarioActual usuarioActual;

    public OrdenServicioServiceImpl(
            OrdenServicioRepository ordenServicioRepository,
            EstadoOrdenRepository estadoOrdenRepository,
            NotificacionService notificacionService,
            UsuarioActual usuarioActual) {
        this.ordenServicioRepository = ordenServicioRepository;
        this.estadoOrdenRepository = estadoOrdenRepository;
        this.notificacionService = notificacionService;
        this.usuarioActual = usuarioActual;
    }

    @Override
    protected IGenericRepository<OrdenServicio, Integer> getRepo() {
        return ordenServicioRepository;
    }

    @Override
    protected String nombreRecurso() {
        return "OrdenServicio";
    }

    /**
     * Al editar NO se copian: numero de orden, cliente (la orden es de quien
     * trajo el equipo) ni estado (se cambia con cambiarEstado). El tecnico
     * responsable solo lo reasigna el ADMINISTRADOR.
     */
    @Override
    protected void copiarDatos(OrdenServicio origen, OrdenServicio destino) {
        if (esRol(Roles.ADMIN)) {
            destino.setTecnico(origen.getTecnico());
        }
        destino.setEquipo(origen.getEquipo());
        destino.setMarca(origen.getMarca());
        destino.setModelo(origen.getModelo());
        destino.setNumeroSerie(origen.getNumeroSerie());
        destino.setDescripcionFalla(origen.getDescripcionFalla());
        destino.setDiagnostico(origen.getDiagnostico());
        destino.setTrabajoRealizado(origen.getTrabajoRealizado());
        destino.setFechaEntregaEstimada(origen.getFechaEntregaEstimada());
        destino.setCostoEstimado(origen.getCostoEstimado());
        destino.setCostoFinal(origen.getCostoFinal());
    }

    // ------------------------------------------------------------- reglas

    /**
     * Una orden nueva SIEMPRE empieza en el primer estado del flujo
     * ("Recibido"). Si la registra un TECNICO, queda asignada a el.
     */
    @Override
    @Transactional
    public OrdenServicio crear(OrdenServicio orden) {
        orden.setEstado(estadoOrdenRepository.findAllByOrderByOrdenFlujoAsc().getFirst());
        if (esRol(Roles.TECNICO)) {
            usuarioActual.obtener().ifPresent(orden::setTecnico);
        }
        validarEntrega(orden.getFechaEntregaEstimada(), LocalDate.now());
        return super.crear(orden);
    }

    /** Una orden cerrada (Entregado o Cancelado) ya no se modifica. */
    @Override
    @Transactional
    public OrdenServicio actualizar(Integer id, OrdenServicio datos) {
        OrdenServicio orden = buscarPorId(id);
        validarQuePuedeModificar(orden);
        validarEntrega(datos.getFechaEntregaEstimada(), orden.getFechaIngreso().toLocalDate());
        return super.actualizar(id, datos);
    }

    /** DELETE no borra: cancela la orden. */
    @Override
    @Transactional
    public void eliminar(Integer id) {
        cancelar(id, "Cancelada desde el sistema");
    }

    /**
     * Pasa la orden a "Cancelado". El trigger exige diagnostico y costo final
     * para cerrarla: si no los tiene, se completan con el motivo y S/ 0.
     */
    @Override
    @Transactional
    public OrdenServicio cancelar(Integer idOrden, String motivo) {
        if (!esRol(Roles.ADMIN)) {
            throw new IllegalArgumentException("Solo el administrador puede cancelar una orden.");
        }
        if (motivo == null || motivo.trim().length() < 5) {
            throw new IllegalArgumentException("Escribe el motivo de la cancelacion (minimo 5 caracteres).");
        }
        OrdenServicio orden = buscarPorId(idOrden);
        validarQuePuedeModificar(orden);
        String texto = "Orden cancelada: " + motivo.trim();
        if (orden.getDiagnostico() == null || orden.getDiagnostico().trim().length() < 10) {
            orden.setDiagnostico(texto);
        }
        orden.setTrabajoRealizado(orden.getTrabajoRealizado() == null || orden.getTrabajoRealizado().isBlank()
                ? texto : orden.getTrabajoRealizado() + "\n" + texto);
        if (orden.getCostoFinal() == null) {
            orden.setCostoFinal(BigDecimal.ZERO);
        }
        orden.setEstado(estadoCancelado());
        return ordenServicioRepository.save(orden);
    }

    /**
     * El estado solo AVANZA: no se vuelve a un paso anterior, y para marcarla
     * como entregada primero tiene que estar en el paso previo ("Reparado").
     * A "Cancelado" se llega con cancelar(), que pide el motivo.
     */
    @Override
    @Transactional
    public OrdenServicio cambiarEstado(Integer idOrden, Integer idEstado) {
        OrdenServicio orden = buscarPorId(idOrden);
        validarQuePuedeModificar(orden);
        EstadoOrden estado = estadoOrdenRepository.findById(idEstado)
                .orElseThrow(() ->
                        new RecursoNoEncontradoException("EstadoOrden", idEstado));
        EstadoOrden actual = orden.getEstado();
        if (estado.getIdEstado().equals(actual.getIdEstado())) {
            return orden;
        }
        if (esCancelado(estado)) {
            throw new IllegalArgumentException("Para cancelar la orden usa la opcion Cancelar (pide el motivo).");
        }
        // El vendedor (mostrador) solo registra la entrega al cliente.
        if (esRol(Roles.VENDEDOR) && !Boolean.TRUE.equals(estado.getEsFinal())) {
            throw new IllegalArgumentException("El vendedor solo puede registrar la entrega del equipo al cliente.");
        }
        if (estado.getOrdenFlujo() < actual.getOrdenFlujo()) {
            throw new IllegalArgumentException("La orden ya esta en '" + actual.getNombre()
                    + "': no puede volver a '" + estado.getNombre() + "'.");
        }
        if (Boolean.TRUE.equals(estado.getEsFinal()) && estado.getOrdenFlujo() - actual.getOrdenFlujo() > 1) {
            throw new IllegalArgumentException("Antes de marcarla como '" + estado.getNombre()
                    + "' la orden debe pasar por el paso anterior.");
        }
        orden.setEstado(estado);
        OrdenServicio guardada = ordenServicioRepository.save(orden);

        // Un estado final que no sea "Cancelado" = el equipo esta listo.
        if (Boolean.TRUE.equals(estado.getEsFinal())
                && !ESTADO_CANCELADO.equalsIgnoreCase(estado.getNombre())) {
            notificacionService.notificar("ORDEN_FINALIZADA", "Equipo listo para entregar",
                    "La orden %s (%s de %s) paso a '%s'. Avisa al cliente para el recojo."
                            .formatted(orden.getNumeroOrden(), orden.getEquipo(),
                                    orden.getCliente().getNombres(), estado.getNombre()),
                    "/pages/ordenes-servicio", "orden-fin:" + idOrden,
                    Roles.ADMIN, Roles.VENDEDOR, Roles.TECNICO);
        }
        return guardada;
    }

    // ------------------------------------------------------------- tablero

    @Override
    @Transactional(readOnly = true)
    public List<OrdenServicio> tablero(String buscar, String grupo, Integer idEstado, Integer idTecnico,
                                       LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        String texto = buscar == null ? "" : buscar.trim().toLowerCase();
        String g = grupo == null || grupo.isBlank() ? "EN_CURSO" : grupo.trim().toUpperCase();
        Integer tecnico = esRol(Roles.TECNICO) ? idUsuarioActual() : idTecnico;
        int pasoListo = pasoAntesDeEntregar();
        LocalDate hoy = LocalDate.now();

        return visibles().stream()
                .filter(o -> tecnico == null || o.getTecnico().getIdUsuario().equals(tecnico))
                .filter(o -> idEstado == null || o.getEstado().getIdEstado().equals(idEstado))
                .filter(o -> desde == null || !o.getFechaIngreso().toLocalDate().isBefore(desde))
                .filter(o -> hasta == null || !o.getFechaIngreso().toLocalDate().isAfter(hasta))
                .filter(o -> switch (g) {
                    case "EN_CURSO" -> !esFinal(o);
                    case "LISTAS" -> !esFinal(o) && o.getEstado().getOrdenFlujo() == pasoListo;
                    case "VENCIDAS" -> estaVencida(o, hoy);
                    case "ENTREGADAS" -> esFinal(o) && !esCancelado(o.getEstado());
                    case "CANCELADAS" -> esCancelado(o.getEstado());
                    case "TODAS" -> true;
                    default -> throw new IllegalArgumentException("Grupo no valido: " + grupo);
                })
                .filter(o -> texto.isEmpty() || contiene(o, texto))
                // Primero las mas urgentes: vencidas, luego por entrega estimada.
                .sorted(Comparator.comparing((OrdenServicio o) -> !estaVencida(o, hoy))
                        .thenComparing(o -> esFinal(o))
                        .thenComparing(OrdenServicio::getFechaEntregaEstimada,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(OrdenServicio::getFechaIngreso, Comparator.reverseOrder()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OrdenTableroResponse.Resumen resumen() {
        Integer tecnico = esRol(Roles.TECNICO) ? idUsuarioActual() : null;
        int pasoListo = pasoAntesDeEntregar();
        LocalDate hoy = LocalDate.now();
        LocalDateTime inicioMes = hoy.withDayOfMonth(1).atStartOfDay();
        List<OrdenServicio> ordenes = visibles().stream()
                .filter(o -> tecnico == null || o.getTecnico().getIdUsuario().equals(tecnico))
                .toList();
        long enCurso = ordenes.stream().filter(o -> !esFinal(o)).count();
        long vencidas = ordenes.stream().filter(o -> estaVencida(o, hoy)).count();
        long listas = ordenes.stream()
                .filter(o -> !esFinal(o) && o.getEstado().getOrdenFlujo() == pasoListo).count();
        long entregadas = ordenes.stream().filter(o -> esFinal(o) && !esCancelado(o.getEstado())
                && o.getFechaEntregaReal() != null && !o.getFechaEntregaReal().isBefore(inicioMes)).count();
        long canceladas = ordenes.stream().filter(o -> esCancelado(o.getEstado())
                && o.getFechaEntregaReal() != null && !o.getFechaEntregaReal().isBefore(inicioMes)).count();
        return new OrdenTableroResponse.Resumen(enCurso, vencidas, listas, entregadas, canceladas);
    }

    // ------------------------------------------------------------- apoyo

    private List<OrdenServicio> visibles() {
        return ordenServicioRepository.findAll();
    }

    /**
     * Cerrada = no se toca. Ademas, un TECNICO solo modifica las ordenes que
     * tiene asignadas (el administrador, todas).
     */
    private void validarQuePuedeModificar(OrdenServicio orden) {
        if (esFinal(orden)) {
            throw new IllegalArgumentException("La orden " + orden.getNumeroOrden() + " ya esta '"
                    + orden.getEstado().getNombre() + "': una orden cerrada no se puede modificar.");
        }
        if (esRol(Roles.TECNICO) && !orden.getTecnico().getIdUsuario().equals(idUsuarioActual())) {
            throw new IllegalArgumentException("Solo puedes modificar las ordenes que tienes asignadas.");
        }
    }

    /** Entrega estimada: no antes del ingreso ni mas de MESES_MAXIMOS_ENTREGA despues. */
    private static void validarEntrega(LocalDate entrega, LocalDate ingreso) {
        if (entrega == null) {
            return;
        }
        if (entrega.isBefore(ingreso)) {
            throw new IllegalArgumentException("La entrega estimada no puede ser antes del ingreso del equipo.");
        }
        if (entrega.isAfter(ingreso.plusMonths(MESES_MAXIMOS_ENTREGA))) {
            throw new IllegalArgumentException("La entrega estimada no puede pasar de "
                    + MESES_MAXIMOS_ENTREGA + " meses desde el ingreso.");
        }
    }

    private static boolean esFinal(OrdenServicio o) {
        return Boolean.TRUE.equals(o.getEstado().getEsFinal());
    }

    private static boolean esCancelado(EstadoOrden e) {
        return ESTADO_CANCELADO.equalsIgnoreCase(e.getNombre());
    }

    private static boolean estaVencida(OrdenServicio o, LocalDate hoy) {
        return !esFinal(o) && o.getFechaEntregaEstimada() != null && o.getFechaEntregaEstimada().isBefore(hoy);
    }

    /** El ultimo paso que no es final (en los datos: "Reparado" = listo para entregar). */
    private int pasoAntesDeEntregar() {
        return estadoOrdenRepository.findAllByOrderByOrdenFlujoAsc().stream()
                .filter(e -> !Boolean.TRUE.equals(e.getEsFinal()))
                .mapToInt(e -> e.getOrdenFlujo())
                .max().orElse(-1);
    }

    private static boolean contiene(OrdenServicio o, String texto) {
        String todo = String.join(" ", o.getNumeroOrden(), o.getEquipo(),
                o.getMarca() == null ? "" : o.getMarca(), o.getModelo() == null ? "" : o.getModelo(),
                o.getCliente().getNombres(), o.getCliente().getNumeroDocumento(),
                o.getTecnico().getNombres(), o.getTecnico().getApellidos()).toLowerCase();
        return todo.contains(texto);
    }

    private boolean esRol(String rol) {
        return usuarioActual.rol().filter(rol::equals).isPresent();
    }

    private Integer idUsuarioActual() {
        return usuarioActual.obtener().map(Usuario::getIdUsuario)
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario."));
    }

    private EstadoOrden estadoCancelado() {
        return estadoOrdenRepository.findByNombreIgnoreCase(ESTADO_CANCELADO)
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "EstadoOrden con nombre", ESTADO_CANCELADO));
    }

    /** Busqueda paginada con la consulta JPQL del repositorio. */
    @Override
    protected Page<OrdenServicio> buscar(String texto, Pageable pageable) {
        return ordenServicioRepository.buscar(texto, pageable);
    }
}
