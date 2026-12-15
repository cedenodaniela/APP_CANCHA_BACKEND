# Imagen del backend de CanchApp para los ambientes desplegados (DERCAS §6.4).
# Las pruebas no corren aquí: las corre el CI (necesitan Docker para Testcontainers).
# La configuración llega por variables de entorno (ver .env.despliegue.example); nada secreto se copia.

FROM maven:3.9-eclipse-temurin-17 AS compilacion
WORKDIR /fuente
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package && cp target/canchapp-backend-*.jar /fuente/app.jar

# JRE sobre Ubuntu (no Alpine): la conversión a WebP usa una librería nativa compilada para glibc.
FROM eclipse-temurin:17-jre
ENV TZ=America/Guayaquil
RUN useradd --system --create-home canchapp
USER canchapp
WORKDIR /app
COPY --from=compilacion /fuente/app.jar app.jar
# La plataforma revisa GET /salud (SaludController) y asigna el puerto con PORT.
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
