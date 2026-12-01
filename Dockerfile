# =====================================================================
#  SIVER - Backend (Spring Boot) en Apache Tomcat 11, para Render
#
#  Render no ejecuta Java directamente: construye esta imagen de Docker
#  desde el repositorio de GitHub y la corre como un Web Service.
#
#  Construccion en dos etapas (multi-stage):
#    1. "build":  Maven compila y empaqueta target/siver.war
#    2. final:    imagen oficial de Tomcat 11 con Java 21, solo con el WAR
#
#  La imagen NO lleva el codigo fuente ni credenciales: DB_*, JWT_* y
#  CORS_ORIGINS se configuran en Render (pestana Environment).
# =====================================================================

# ---------- Etapa 1: compilar ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Primero solo el pom: si no cambian las dependencias, Docker reutiliza esta
# capa y no las vuelve a descargar en cada construccion.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline

# lombok.config es OBLIGATORIO: le dice a Lombok que copie @Qualifier al
# constructor. Sin el, cada controlador recibiria el ModelMapper por defecto
# (sin sus reglas) y la API responderia los ids en null.
COPY lombok.config .
COPY src ./src
# Las pruebas necesitan una base de datos: se ejecutan en la PC (mvnw test).
# Aqui solo se empaqueta.
RUN mvn -q -B -DskipTests package

# ---------- Etapa 2: Tomcat 11 ----------
FROM tomcat:11.0-jdk21-temurin

# Memoria: el plan gratuito de Render da 512 MB para TODO el contenedor.
# Si la JVM pasa de ahi, Render reinicia el servicio. Por eso se limita:
#   -Xmx256m                      datos de la aplicacion (heap)
#   -XX:MaxMetaspaceSize=160m     clases de Spring, Hibernate, POI...
#   -XX:ReservedCodeCacheSize=48m y TieredStopAtLevel=1: compilador JIT mas liviano
#   -XX:+UseSerialGC, -Xss512k    recolector de basura y pilas de hilos pequenos
ENV TZ=America/Lima \
    JAVA_OPTS="-Duser.timezone=America/Lima -Xms128m -Xmx256m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xss512k"

# Se quitan las aplicaciones de ejemplo de Tomcat (manager, docs...): menos
# superficie de ataque y arranque mas rapido.
RUN rm -rf /usr/local/tomcat/webapps/*

# Como ROOT.war la aplicacion queda en la raiz: https://<servicio>.onrender.com/api
COPY --from=build /app/target/siver.war /usr/local/tomcat/webapps/ROOT.war

EXPOSE 8080
CMD ["catalina.sh", "run"]
