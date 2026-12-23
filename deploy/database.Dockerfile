FROM postgres:17-alpine3.24@sha256:b1a82bbd00d3a590fa07ae000cf6043af30b41589fe4d1bfc758239d5ea610d7
ARG SOURCE_COMMIT=unknown
LABEL org.opencontainers.image.revision=$SOURCE_COMMIT
# Official entrypoint calls gosu only when uid=0. This image initializes/runs as postgres.
# New Docker volumes inherit the publisher's postgres-owned data directory. No root phase.
USER root
RUN rm /usr/local/bin/gosu
# The digest fixes the publisher layers; Alpine security fixes released since then come from its signed repository.
RUN apk upgrade --no-cache
USER postgres
