# syntax=docker/dockerfile:1
# Build from the project root, whose .dockerignore applies: docker build -f web/Dockerfile .
FROM node:22-alpine AS deps
WORKDIR /app
COPY web/package.json web/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci

FROM node:22-alpine AS build
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1
# next.config.ts reads this while building: the host that product images may come from.
ARG MEDIA_ORIGIN=http://localhost:9000
ENV MEDIA_ORIGIN=$MEDIA_ORIGIN
COPY web ./
COPY --from=deps /app/node_modules ./node_modules
# public/ is optional in Next.js, but the copy below needs it to exist.
RUN mkdir -p public && npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=3000 HOSTNAME=0.0.0.0 NEXT_TELEMETRY_DISABLED=1
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
COPY --from=build --chown=app:app /app/public ./public
COPY --from=build --chown=app:app /app/.next/standalone ./
COPY --from=build --chown=app:app /app/.next/static ./.next/static
USER 10001
EXPOSE 3000
CMD ["node", "server.js"]
