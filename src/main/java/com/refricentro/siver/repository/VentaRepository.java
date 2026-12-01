package com.refricentro.siver.repository;

import com.refricentro.siver.model.Venta;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Acceso a datos de la cabecera de las ventas. */
@Repository
public interface VentaRepository extends IGenericRepository<Venta, Integer> {

    @Override
    @EntityGraph(attributePaths = {"cliente", "usuario"})
    List<Venta> findAll();

    @Override
    @EntityGraph(attributePaths = {"cliente", "usuario"})
    Optional<Venta> findById(Integer id);

    @Override
    @EntityGraph(attributePaths = {"cliente", "usuario"})
    Page<Venta> findAll(Pageable pageable);

    /**
     * Busqueda paginada por numero de comprobante o nombre del cliente, con
     * filtros opcionales de tipo (BOLETA, FACTURA...) y estado (EMITIDA o
     * ANULADA). Texto vacio o null en tipo/estado = no filtra por eso.
     *
     * JPQL con parametro NOMBRADO: el texto viaja como :texto y se enlaza con
     * @Param. Nunca se concatena dentro de la consulta, asi que un texto como
     * "' OR 1=1 --" se busca tal cual y no puede inyectar SQL.
     */
    @EntityGraph(attributePaths = {"cliente", "usuario"})
    @Query("""
        SELECT v FROM Venta v JOIN v.cliente c
         WHERE (:tipo IS NULL OR v.tipoComprobante = :tipo)
           AND (:estado IS NULL OR v.estado = :estado)
           AND (:texto = ''
                OR LOWER(v.numeroComprobante) LIKE LOWER(CONCAT('%', :texto, '%'))
                OR LOWER(c.nombres) LIKE LOWER(CONCAT('%', :texto, '%')))
        """)
    Page<Venta> buscar(@Param("texto") String texto,
                       @Param("tipo") Venta.TipoComprobante tipo,
                       @Param("estado") Venta.EstadoVenta estado,
                       Pageable pageable);
}
