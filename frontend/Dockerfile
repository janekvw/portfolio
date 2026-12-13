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
# Cloudflare's addresses, used by the Caddyfile. Source: https://www.cloudflare.com/ips/
ENV CLOUDFLARE_IPS="173.245.48.0/20 103.21.244.0/22 103.22.200.0/22 103.31.4.0/22 141.101.64.0/18 108.162.192.0/18 190.93.240.0/20 188.114.96.0/20 197.234.240.0/22 198.41.128.0/17 162.158.0.0/15 104.16.0.0/13 104.24.0.0/14 172.64.0.0/13 131.0.72.0/22 2400:cb00::/32 2606:4700::/32 2803:f800::/32 2405:b500::/32 2405:8100::/32 2a06:98c0::/29 2c0f:f248::/32"
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /build/dist /srv
USER web
EXPOSE 80 443
