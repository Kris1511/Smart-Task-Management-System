FROM node:22.24.0-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# The small variant: only what Nginx itself needs, so there is less that can have a weakness.
FROM nginx:1.30.9-alpine-slim
# Security updates that are newer than the base image. Nginx itself stays at the version above.
# Then for an ordinary user and a read-only file system: everything Nginx writes goes to /tmp.
RUN apk upgrade --no-cache \
 && sed -i -e '/^user /d' -e 's#^pid .*#pid /tmp/nginx.pid;#' /etc/nginx/nginx.conf \
 && for kind in client_body proxy fastcgi uwsgi scgi; do echo "${kind}_temp_path /tmp/$kind;"; done > /etc/nginx/conf.d/temp-paths.conf
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html
# Listens on 8080.
USER 101:101
ENTRYPOINT ["nginx", "-g", "daemon off;"]
# The base image has a command of its own, which would become an argument.
CMD []
