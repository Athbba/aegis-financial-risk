FROM nginx:stable-alpine-slim@sha256:2192246648c6f5e77d39051cc572201eca0eb006a4bad0347eeab4768415b682 AS runtime-base
ARG SOURCE_COMMIT=unknown
LABEL org.opencontainers.image.revision=$SOURCE_COMMIT
# The digest fixes the publisher layers; Alpine security fixes released since then come from its signed repository.
# Nginx itself stays at the publisher's pinned version. The slim image carries no optional modules.
RUN apk upgrade --no-cache
# Run without root: the PID and every temporary path must be under the writable /tmp mount.
RUN sed -i -e '/^user /d' -e 's,^pid .*,pid /tmp/nginx.pid;,' \
      -e 's,^http {,http {\n    client_body_temp_path /tmp/client_temp;\n    proxy_temp_path /tmp/proxy_temp;\n    fastcgi_temp_path /tmp/fastcgi_temp;\n    uwsgi_temp_path /tmp/uwsgi_temp;\n    scgi_temp_path /tmp/scgi_temp;,' /etc/nginx/nginx.conf \
    && grep -q '^pid /tmp/nginx.pid;' /etc/nginx/nginx.conf \
    && [ "$(grep -c '_temp_path /tmp/' /etc/nginx/nginx.conf)" = 5 ]
USER nginx
COPY --chown=nginx:nginx --chmod=644 nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 8080

# Optional offline packaging path after a successful local `npm run build`.
FROM runtime-base AS prebuilt
COPY --chown=nginx:nginx dist /usr/share/nginx/html

FROM node:24-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM runtime-base AS final
COPY --from=build --chown=nginx:nginx /build/dist /usr/share/nginx/html
