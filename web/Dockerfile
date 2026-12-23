FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# The image allow-list is part of the build. Everything else is read when the container starts.
ARG MEDIA_ORIGIN
ENV MEDIA_ORIGIN=$MEDIA_ORIGIN NEXT_TELEMETRY_DISABLED=1
RUN test -n "$MEDIA_ORIGIN" && npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production PORT=3000 HOSTNAME=0.0.0.0 NEXT_TELEMETRY_DISABLED=1
RUN addgroup -S app && adduser -S app -G app
COPY --from=build --chown=app:app /app/.next/standalone ./
COPY --from=build --chown=app:app /app/.next/static ./.next/static
USER app
EXPOSE 3000
CMD ["node", "server.js"]
