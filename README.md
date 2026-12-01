# SIVER - Backend

API REST de SIVER (Refricentro Peregrino): ventas, inventario, órdenes de servicio técnico,
reportes y auditoría.

- Java 21 · Spring Boot 4.1 · Spring Security + JWT · JPA/Hibernate · PostgreSQL 18
- Se empaqueta como `siver.war` y se despliega en Apache Tomcat 11 dentro de Docker, en Render (base de datos en Neon).

## Cómo levantarlo

1. **Base de datos**: en pgAdmin crear la base `siver_bd`, abrir el *Query Tool* y ejecutar
   [`docs/sql/siver_bd.sql`](docs/sql/siver_bd.sql) (tablas, triggers, vista y datos de demostración).
2. **Variables de entorno**: copiar `.env.example` como `.env` y poner la clave de postgres y el `JWT_SECRET`.
3. **Arrancar**: `./mvnw spring-boot:run` → API en `http://localhost:8080/api`,
   Swagger en `http://localhost:8080/swagger-ui/index.html`.

Usuarios de demostración: `admin@refricentro.pe` / `Admin2026` · `ksanchez@refricentro.pe` / `Vendedor2026`
· `lgutierrez@refricentro.pe` / `Tecnico2026`.

## Cómo viaja una petición

```
Angular ──HTTP + JWT──> security (JwtAuthFilter) ──> controller ──> service ──> repository ──> PostgreSQL
                                                         │             │
                                                   dto (entra/sale)  model (entidades)
                         exception (ManejadorGlobalErrores) convierte cualquier error en JSON
```

## Qué hay en cada carpeta (`src/main/java/com/refricentro/siver`)

| Carpeta | Qué contiene | Clases |
|---|---|---|
| *(raíz)* | Arranque de la aplicación | `SiverApplication` (con `mvnw spring-boot:run`), `ServletInitializer` (cuando corre como WAR en Tomcat) |
| `config/` | Configuración general (`@Configuration`) | `SecurityConfig` (qué rutas son públicas y qué rol entra a cada módulo), `CorsConfig` (deja que Angular llame a la API), `MapperConfig` (ModelMapper), `OpenApiConfig` (Swagger), `WebConfig` + `AuditoriaInterceptor` (registran en la tabla auditoría cada cambio), `ValidationConfig` (mensajes de validación), `ZonaHorariaConfig` (hora de Lima) |
| `controller/` | Los endpoints REST (`@RestController`). Reciben la petición, llaman al service y responden con `ResponseEntity` | `ControladorGenerico` (CRUD común: listar, paginado, buscar, crear, actualizar, eliminar) y un controlador por módulo: `Auth`, `Rol`, `Usuario`, `Cliente`, `Categoria`, `Proveedor`, `Producto`, `MovimientoInventario`, `Venta`, `EstadoOrden`, `OrdenServicio`, `Dashboard`, `Reporte`, `Notificacion`, `Auditoria` |
| `dto/` | Lo que entra y sale por la API, para no exponer las entidades (por ejemplo, la clave del usuario) | `XxxRequest` (lo que entra, con validaciones `@NotBlank`, `@Size`...), `XxxResponse` (lo que sale), `PaginaResponse` (formato de las páginas), `TablaReporte` (un reporte para JSON, PDF o Excel) |
| `exception/` | Manejo de errores | `ManejadorGlobalErrores` (`@RestControllerAdvice`: 400, 403, 404, 409...), `ErrorRespuesta` (formato único del error), `RecursoNoEncontradoException` (→ 404) |
| `model/` | Entidades JPA: una clase por tabla | `Rol`, `Usuario`, `Cliente`, `Categoria`, `Proveedor`, `Producto`, `Venta`, `DetalleVenta`, `MovimientoInventario`, `EstadoOrden`, `OrdenServicio`, `Auditoria`, `Notificacion`, `NotificacionLectura` + `NotificacionLecturaId` (clave compuesta, N:M), `Activable` (entidades con borrado lógico), `enums/` (`TipoMovimiento`, `UnidadMedida`) |
| `repository/` | Acceso a datos (`JpaRepository`). Solo consultas, sin lógica | `IGenericRepository` (base común) y un repositorio por entidad. Las búsquedas usan JPQL con parámetros nombrados (`:texto`), así no hay inyección SQL |
| `security/` | Login y JWT | `JwtUtil` (crea y valida el token), `JwtAuthFilter` (lee el token en cada petición), `DetalleUsuarioService` (busca al usuario por correo), `UsuarioActual` (quién hace la petición), `Roles` (ADMINISTRADOR, VENDEDOR, TECNICO), `PuntoEntradaNoAutorizado` (401), `AccesoDenegado` (403) |
| `service/` | Interfaces: **qué** hace cada módulo | `CrudService` (contrato CRUD común) y una interfaz por módulo |
| `service/impl/` | Implementaciones: **cómo** lo hace (lógica de negocio, `@Transactional`) | `ServicioGenerico` (CRUD escrito una sola vez), `ServicioSoftDelete` (eliminar = desactivar), una implementación por módulo, `CorreoNotificador` (correos en segundo plano) |
| `util/` | Ayudas reutilizables | `MapperUtil` (convierte listas con ModelMapper), `ExportadorPdf` (reportes y comprobantes en PDF), `ExportadorExcel` (reportes en .xlsx) |

`src/main/resources/`: `application.properties` (configuración; las claves vienen del `.env`),
`application-prod.properties` (ajustes para el servidor) y `messages.properties` (mensajes de validación).

`src/test/`: pruebas de integración (seguridad, rollback de una venta) y del controlador de clientes.

## Lógica que vive en la base de datos

Los **triggers** de PostgreSQL (en `docs/sql/siver_bd.sql`) hacen el trabajo de cada venta:

| Trigger | Qué hace |
|---|---|
| `trg_venta_before_insert` | Solo deja emitir FACTURA a clientes con RUC |
| `trg_detalle_venta_before_insert` | Revisa que el producto esté activo y tenga stock; calcula el subtotal de la línea |
| `trg_detalle_venta_after_insert` | Descuenta el stock, escribe la SALIDA en el kardex y recalcula subtotal, IGV (18%) y total |
| `trg_orden_before_update` | No deja cerrar una orden sin diagnóstico ni costo final |

## Otras carpetas

| Carpeta | Contenido |
|---|---|
| `docs/sql/siver_bd.sql` | Script único de la base de datos (pgAdmin) |
| `docs/SIVER.postman_collection.json` | Colección de Postman con las pruebas de la API |
| `Dockerfile` | Cómo Render construye y ejecuta el backend (Maven → Tomcat 11) |
| `despliegue/README.md` | Guía paso a paso del despliegue en Render + Neon |
