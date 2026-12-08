# ==============================================================================
# Multi-stage Dockerfile for Stationery Shop Management System
# Runs:
#   - Java 21 + JavaFX 21 Desktop GUI in Xvfb + noVNC (browser port 6080)
#   - Embedded Java REST API + Web POS Interface (port 8085)
#   - Unified Nginx Gateway for single-tunnel hosting (port 8080)
# ==============================================================================

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    libgtk-3-0 libgl1 libxxf86vm1 libxext6 libxrender1 libxtst6 libxi6 \
    libfreetype6 fontconfig fonts-dejavu-core \
    xvfb x11vnc novnc websockify fluxbox nginx \
    && rm -rf /var/lib/apt/lists/*

# Redirect / on port 6080 directly into autoconnected JavaFX noVNC view
RUN printf '<!DOCTYPE html><html><head><meta http-equiv="refresh" content="0; url=vnc.html?autoconnect=true&resize=scale"></head><body></body></html>\n' > /usr/share/novnc/index.html

COPY --from=build /app/target/stationery-shop-management-1.0.0.jar /app/app.jar
COPY --from=build /app/target/lib /app/lib
COPY config /app/config
COPY docker/entrypoint.sh /app/entrypoint.sh
COPY docker/nginx.conf /etc/nginx/nginx.conf

RUN sed -i 's/\r$//' /app/entrypoint.sh /etc/nginx/nginx.conf \
    && chmod +x /app/entrypoint.sh

EXPOSE 8080 8085 6080

ENTRYPOINT ["/app/entrypoint.sh"]
