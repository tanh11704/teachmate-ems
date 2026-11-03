FROM node:22-alpine AS build

ARG APP_NAME
# Vite inlines these at build time; values left empty keep the localhost fallbacks in code.
ARG VITE_API_BASE_URL
ARG VITE_AUTH_WEB_URL
ARG VITE_STUDENT_WEB_URL
ARG VITE_GOOGLE_CLIENT_ID
ARG VITE_EDUCATOR_CALLBACK
ARG VITE_STUDENT_CALLBACK
ARG VITE_PARENT_CALLBACK
ARG VITE_ADMIN_CALLBACK
WORKDIR /workspace

RUN npm install --global pnpm@10.17.1
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
COPY packages ./packages
COPY apps ./apps
RUN pnpm install --frozen-lockfile
# An empty variable would reach the bundle as "" and bypass the `??` fallbacks, so unset it.
RUN for name in $(env | sed -n 's/^\(VITE_[A-Z_]*\)=$/\1/p'); do unset "$name"; done \
  && pnpm --filter "@teachmate/${APP_NAME}" build \
  && cp -R "apps/${APP_NAME}/dist" /web-dist

FROM nginx:1.29-alpine

COPY infrastructure/docker/nginx-spa.conf /etc/nginx/conf.d/default.conf
COPY --from=build /web-dist /usr/share/nginx/html
EXPOSE 80

# busybox wget tries ::1 for "localhost", but nginx only listens on IPv4.
HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget --quiet --tries=1 --spider http://127.0.0.1/ || exit 1
