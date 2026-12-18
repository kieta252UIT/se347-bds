FROM node:22-alpine AS build
WORKDIR /build

COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY frontend/index.html frontend/vite.config.ts frontend/tsconfig.json frontend/tsconfig.app.json frontend/tsconfig.node.json frontend/eslint.config.js ./
COPY frontend/public ./public
COPY frontend/src ./src
RUN npm run build

FROM caddy:2.11-alpine
COPY --from=build /build/dist /srv/frontend
COPY proxy/Caddyfile.docker /etc/caddy/Caddyfile

EXPOSE 80 443
