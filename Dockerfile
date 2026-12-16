FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,id=techbuild-gradle,target=/root/.gradle,sharing=locked \
    --mount=type=cache,id=techbuild-yarn,target=/root/.cache/yarn,sharing=locked \
    chmod +x gradlew && ./gradlew --no-daemon --build-cache --console=plain \
    :backend:test :backend:installDist :frontend:wasmJsBrowserDistribution

FROM eclipse-temurin:21-jre AS api
RUN apt-get update && apt-get install -y --no-install-recommends fonts-dejavu-core curl && rm -rf /var/lib/apt/lists/* && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /src/backend/build/install/backend/ ./
COPY catalog/source.json ./catalog/source.json
ENV PDF_FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf
USER app
EXPOSE 8080
ENTRYPOINT ["/app/bin/backend"]

FROM nginx:1.28-alpine AS web
COPY --from=build /src/frontend/build/dist/wasmJs/productionExecutable/ /usr/share/nginx/html/
COPY docker/nginx.conf /etc/nginx/templates/default.conf.template
EXPOSE 80 443
