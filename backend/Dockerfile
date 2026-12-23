FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70 AS runtime-base
ARG SOURCE_COMMIT=unknown
LABEL org.opencontainers.image.revision=$SOURCE_COMMIT
WORKDIR /app
# No server-side font/image rendering: all financial charts are client-side SVG.
# Remove optional font packages via the publisher APK database, never arbitrary shared-library deletion.
RUN apk --no-network del fontconfig ttf-dejavu \
    && addgroup -S aegis && adduser -S -G aegis aegis
# The digest fixes the publisher layers; Alpine security fixes released since then come from its signed repository.
RUN apk upgrade --no-cache
USER aegis
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "app.jar"]

# Optional offline packaging path after a successful local `mvn verify`.
FROM runtime-base AS prebuilt
COPY --chown=aegis:aegis target/aegis-0.1.0.jar app.jar

FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
RUN mvn -B -ntp -DskipTests package

FROM runtime-base AS final
COPY --from=build --chown=aegis:aegis /build/target/aegis-0.1.0.jar app.jar
