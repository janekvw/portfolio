# syntax=docker/dockerfile:1
# check=skip=SecretsUsedInArgOrEnv

# Step 1: build the Vue pages. Node is only needed here.
FROM node:24-alpine AS build
WORKDIR /build
# Packages first: this step is skipped as long as the lockfile stays the same.
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY . .
# The captcha's public key, so not a secret. Vite puts it in the pages while building.
ARG VITE_TURNSTILE_SITE_KEY=""
RUN VITE_TURNSTILE_SITE_KEY="$VITE_TURNSTILE_SITE_KEY" npm run build

# Step 2: the web server with only the finished pages.
FROM caddy:2-alpine AS runtime
# Not root. Caddy keeps its HTTPS certificates in /data.
RUN adduser -S -D -H -u 1001 web && chown -R web /data /config
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /build/dist /srv
USER web
EXPOSE 80 443
