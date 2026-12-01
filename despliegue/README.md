# Despliegue de SIVER en la nube (Render + Neon)

SIVER es una aplicación distribuida de tres componentes. Cada uno corre en un **servidor
independiente** y se comunican por Internet, no dentro de una sola máquina con `localhost`:

| Componente | Tecnología | Dónde se despliega | Dirección |
|---|---|---|---|
| Frontend | Angular 22 (compilado) | **Render** · Static Site | `https://siver-frontend.onrender.com` |
| Backend | Spring Boot 4.1 (`siver.war`) en Apache Tomcat 11 (Java 21) | **Render** · Web Service (Docker) | `https://siver-backend.onrender.com/api` |
| Base de datos | PostgreSQL (`siver_bd`) | **Neon** | `ep-xxxx.<region>.aws.neon.tech:5432` |

Los tres servicios usan el plan **gratuito**. Las direcciones exactas las asigna cada plataforma
al crear el servicio (ver el paso 3 si cambian).

---

## 1. Diagrama de despliegue

```mermaid
flowchart LR
    subgraph USR["Usuario (cualquier PC o celular)"]
        NAV["Navegador web"]
    end

    subgraph RF["Render · Static Site"]
        FE["siver-frontend<br/>Angular compilado (HTML, JS, CSS)<br/>HTTPS"]
    end

    subgraph RB["Render · Web Service (Docker)"]
        BE["siver-backend<br/>Tomcat 11 + siver.war · Java 21<br/>perfil prod · variables de entorno"]
    end

    subgraph NE["Neon"]
        DB[("PostgreSQL<br/>siver_bd")]
    end

    NAV -- "1. HTTPS: descarga la app" --> FE
    NAV -- "2. HTTPS · REST/JSON<br/>Authorization: Bearer JWT" --> BE
    BE -- "3. JDBC :5432 con SSL (sslmode=require)" --> DB
```

Angular se ejecuta **en el navegador**: Render solo le entrega los archivos. Por eso es el
navegador (no el servidor del frontend) el que llama a la API del backend, y por eso el backend
debe autorizar con **CORS** la dirección del frontend.

---

## 2. Qué cambia entre la PC (desarrollo) y la nube (producción)

El código es el mismo. Solo cambian los valores de configuración:

| | En la PC (desarrollo) | En la nube (producción) |
|---|---|---|
| Base de datos | PostgreSQL local (pgAdmin), `localhost:5432` | Neon, `ep-xxxx...neon.tech:5432` con SSL |
| De dónde lee el backend las credenciales | archivo `.env` | pestaña **Environment** de Render |
| URL de la API en Angular | `environment.development.ts` → `http://localhost:8080/api` | `environment.ts` → `https://siver-backend.onrender.com/api` |
| Cómo se ejecuta el backend | `./mvnw spring-boot:run` | Render construye el `Dockerfile` y lo corre en Tomcat 11 |
| Cómo se ejecuta el frontend | `npm start` | Render ejecuta `npm run build` y publica `dist/siver-frontend/browser` |

La **cadena de conexión** está en `src/main/resources/application.properties` y se arma con
variables de entorno; no hay que tocar el código para cambiar de base:

```properties
spring.datasource.url=jdbc:postgresql://${DB_HOST}:${DB_PORT}/${DB_NAME}?sslmode=${DB_SSLMODE}
spring.datasource.username=${DB_USER}
spring.datasource.password=${DB_PASSWORD}
```

---

## 3. Paso a paso

Requisito previo: los dos repositorios (`siver-backend` y `siver-frontend`) en **GitHub**, con
los cambios en la rama `main`. Render despliega desde GitHub.

### Paso 1 · Base de datos en Neon

1. Crear una cuenta en [neon.com](https://neon.com) (se puede entrar con GitHub).
2. **Create project**:
   - Project name: `siver`
   - Postgres version: la más reciente
   - Region: **AWS US East (N. Virginia)** (la misma región que el backend en Render: así la
     consulta entre backend y base viaja menos)
3. En el proyecto, **Databases → New database**: nombre `siver_bd`.
4. Botón **Connect**: elegir la base `siver_bd` y **desactivar "Connection pooling"**. Anotar:
   - **Host**: `ep-xxxx-xxxx.us-east-1.aws.neon.tech`
   - **User**: `neondb_owner` (o el que muestre)
   - **Password**
5. **Cargar las tablas** desde pgAdmin (igual que en la PC):
   1. En pgAdmin: clic derecho en *Servers* → *Register* → *Server...*
   2. Pestaña *General*: Name `Neon - SIVER`.
   3. Pestaña *Connection*: Host = el host de Neon, Port `5432`, Maintenance database `siver_bd`,
      Username y Password los de Neon, activar *Save password*.
   4. Pestaña *Parameters*: SSL mode = **require**. *Save*.
   5. Clic derecho en `siver_bd` (dentro de *Neon - SIVER*) → *Query Tool* → abrir
      [`docs/sql/siver_bd.sql`](../docs/sql/siver_bd.sql) → **F5**.
   6. Debe salir la tabla de comprobación: rol 3, usuario 4, producto 14, venta 6...

### Paso 2 · Backend en Render

1. Crear una cuenta en [render.com](https://render.com) entrando con **GitHub**.
2. **New → Web Service** → elegir el repositorio `siver-backend`.
3. Configuración:
   | Campo | Valor |
   |---|---|
   | Name | `siver-backend` |
   | Region | **Virginia (US East)** |
   | Branch | `main` |
   | Language / Runtime | **Docker** (Render detecta el `Dockerfile`) |
   | Instance Type | **Free** |
4. **Environment Variables** (botón *Add Environment Variable*):
   | Variable | Valor |
   |---|---|
   | `SPRING_PROFILES_ACTIVE` | `prod` |
   | `PORT` | `8080` |
   | `DB_HOST` | el host de Neon |
   | `DB_PORT` | `5432` |
   | `DB_NAME` | `siver_bd` |
   | `DB_USER` | el usuario de Neon |
   | `DB_PASSWORD` | la clave de Neon |
   | `DB_SSLMODE` | `require` |
   | `JWT_SECRET` | una clave larga y aleatoria (mínimo 32 caracteres). En la terminal: `openssl rand -base64 48` |
   | `JWT_EXPIRACION_MS` | `28800000` (8 horas) |
   | `CORS_ORIGINS` | `https://siver-frontend.onrender.com` (la URL del paso 3, sin `/` al final) |
5. *Advanced* → **Health Check Path**: `/v3/api-docs`.
6. **Deploy Web Service**. La primera construcción tarda unos minutos (Maven descarga las
   dependencias). En *Logs* debe aparecer `Server startup in [...] milliseconds`.
7. Probar: `https://siver-backend.onrender.com/swagger-ui/index.html`.

> Si Render no acepta el nombre `siver-backend` (ya lo usa otra persona), le agrega letras al
> final. En ese caso, usar **esa** URL en `environment.ts` del frontend (paso 3).

### Paso 3 · Frontend en Render

1. Verificar que `siver-frontend/src/environments/environment.ts` tenga la URL real del backend:
   ```ts
   HOST: 'https://siver-backend.onrender.com/api',
   ```
   Si se cambió, hacer commit y push a `main`.
2. En Render: **New → Static Site** → elegir el repositorio `siver-frontend`.
3. Configuración:
   | Campo | Valor |
   |---|---|
   | Name | `siver-frontend` |
   | Branch | `main` |
   | Build Command | `npm ci && npm run build` |
   | Publish Directory | `dist/siver-frontend/browser` |
4. **Create Static Site**.
5. Cuando termine, ir a **Redirects/Rewrites** → *Add Rule*:
   | Source | Destination | Action |
   |---|---|---|
   | `/*` | `/index.html` | **Rewrite** |

   Sin esta regla, recargar la página (F5) en `/pages/ventas` da 404, porque esa ruta la maneja
   Angular y no existe como archivo.
6. Si la URL del frontend no quedó como `https://siver-frontend.onrender.com`, actualizar
   `CORS_ORIGINS` en el backend (paso 2.4); Render redespliega solo.

### Paso 4 · Probar de punta a punta

1. Abrir `https://siver-frontend.onrender.com` desde cualquier PC o celular.
2. Iniciar sesión con un usuario de demostración (sección 6).
3. Registrar una venta.
4. En pgAdmin, conectado a **Neon - SIVER**:
   ```sql
   SELECT * FROM venta ORDER BY id_venta DESC LIMIT 1;
   ```
   Debe aparecer la venta recién creada, con el total calculado por el trigger.

---

## 4. Requisitos técnicos del despliegue (cómo se cumple cada uno)

| Req. | Qué pide | Cómo se cumple en SIVER |
|---|---|---|
| 4.1 | La URL de la API no es `localhost` | `environment.ts` apunta a `https://siver-backend.onrender.com/api` antes de `npm run build` |
| 4.2 | Versión de producción y rutas que funcionan al recargar | Render publica `dist/.../browser`; regla *Rewrite* `/*` → `/index.html` |
| 4.3 | Backend como WAR en un servidor de aplicaciones | `<packaging>war</packaging>` + `ServletInitializer`; el `Dockerfile` lo despliega en **Tomcat 11** |
| 4.4 | CORS con el origen real del frontend | Variable `CORS_ORIGINS` = URL del frontend en Render, leída por `CorsConfig` |
| 4.5 | La base acepta conexiones del backend de forma segura | Neon solo acepta conexiones con usuario y clave **y cifradas** (`sslmode=require`) |
| 4.6 | Credenciales y JWT fuera del código | `application.properties` usa `${DB_PASSWORD}`, `${JWT_SECRET}`, `${JWT_EXPIRACION_MS}`; los valores están en Render, no en GitHub |
| 4.7 | JWT de punta a punta y restricciones por rol | `Authorization: Bearer` por HTTPS, `SecurityConfig` (403 por rol) y menús por rol en Angular |
| 4.8 | Módulos con datos reales | Clientes, productos, ventas, órdenes, inventario, reportes, auditoría |
| 4.9 | Un registro creado se ve en la base | Paso 4: la venta registrada aparece en Neon desde pgAdmin |

Además, todo el tráfico va por **HTTPS** (Render y Neon dan certificados válidos), que la guía
menciona como aporte valorable.

---

## 5. Relación con el ODS 9 (industria, innovación e infraestructura)

- **Componentes independientes**: frontend, backend y base de datos se actualizan, reinician o
  escalan por separado. Un cambio en las pantallas solo vuelve a publicar el frontend.
- **Uso eficiente de recursos**: el frontend es un sitio estático (no consume servidor propio);
  el backend corre en un contenedor con la memoria acotada (`-Xmx256m`, ver `Dockerfile`), y los
  servicios gratuitos **se suspenden cuando nadie los usa** (Render a los 15 min, Neon a los
  5 min): no se gasta energía en servidores ociosos.
- **Menos datos por la red**: la paginación del servidor limita cada consulta a 50 registros como
  máximo, y Render entrega los archivos de Angular comprimidos.
- **Infraestructura reproducible**: el `Dockerfile` construye el backend igual en cualquier
  lugar, y cada `push` a GitHub vuelve a desplegar automáticamente.
- **Acceso para una pyme**: Refricentro puede operar con software libre (PostgreSQL, Tomcat,
  Angular) y servicios en la nube sin comprar servidores, empezando gratis y pagando solo si crece.

---

## 6. Usuarios de demostración

| Rol | Correo | Clave | Qué ve |
|---|---|---|---|
| Administrador | admin@refricentro.pe | Admin2026 | Todo: usuarios, roles, catálogos, auditoría, anular ventas |
| Vendedor | ksanchez@refricentro.pe | Vendedor2026 | Dashboard de ventas, ventas, clientes, inventario y reportes de ventas |
| Técnico | lgutierrez@refricentro.pe | Tecnico2026 | Dashboard de órdenes, órdenes de servicio, clientes y reporte de órdenes |

Los crea `docs/sql/siver_bd.sql`.

---

## 7. Límites del plan gratuito (tenerlos en cuenta en la sustentación)

- El backend **se duerme tras 15 minutos sin uso** y tarda alrededor de **1 minuto en despertar**.
  Abrir `https://siver-backend.onrender.com/v3/api-docs` un par de minutos antes de la demo.
- Neon se suspende a los 5 minutos sin uso y despierta en menos de un segundo.
- Render da 512 MB de memoria al backend: por eso el `Dockerfile` limita la JVM.

## 8. Problemas frecuentes

| Síntoma | Causa probable | Solución |
|---|---|---|
| "No se pudo conectar con el servidor" al iniciar sesión | El backend está despertando, o `environment.ts` tiene otra URL | Esperar 1 minuto y reintentar; revisar la URL del backend |
| Error de CORS en la consola del navegador | `CORS_ORIGINS` no coincide con la URL del frontend | Poner la URL exacta (`https://...onrender.com`, sin `/` al final) |
| F5 en `/pages/ventas` da "Not Found" | Falta la regla *Rewrite* del frontend | Paso 3.5 |
| En los logs: `password authentication failed` | `DB_USER` / `DB_PASSWORD` no son los de Neon | Copiarlos de nuevo desde *Connect* en Neon |
| En los logs: `Could not resolve placeholder 'JWT_SECRET'` | Falta la variable | Agregarla en *Environment* del backend |
| El backend se reinicia solo (`Out of memory`) | Pasó los 512 MB | No subir `-Xmx` en el `Dockerfile` |
