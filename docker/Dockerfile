# syntax=docker/dockerfile:1
# One image for trying the app with the demo club, and for running it on any machine with Docker.
# It holds the app with the UI built in; `simulate` runs the fake decoder from the same image.
# See docs/docker.md.

# The build stages run on the build machine's own platform: the jar they make runs anywhere, so a
# multi-platform image (amd64 and arm64) builds it once, natively, and only the small final stage is
# built per platform.
FROM --platform=$BUILDPLATFORM node:26-bookworm-slim AS node

FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS builder
# Node 26's binary links libatomic, which the Temurin (Ubuntu) image does not ship.
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 && rm -rf /var/lib/apt/lists/*
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm \
 && ln -s /usr/local/lib/node_modules/npm/bin/npx-cli.js /usr/local/bin/npx
# The npm that ships with the Node LTS is the one we want; hide the "new npm major available" notice.
ENV NPM_CONFIG_UPDATE_NOTIFIER=false
WORKDIR /build
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties VERSION ./
COPY gradle/ gradle/
COPY buildSrc/ buildSrc/
COPY app/ app/
COPY decoder-protocol/ decoder-protocol/
COPY decoder-simulator/ decoder-simulator/
COPY mapstruct-jooq/ mapstruct-jooq/
COPY frontend/ frontend/
# The docs site bundles the user-facing guides at build time
COPY docs/ docs/
# A Windows checkout can leave CRLF in gradlew, which makes its shebang read "sh\r" ("not found")
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew -PbundleFrontend -PbundleJavadoc :app:bootJar -x test -x generateJooq --no-daemon

FROM eclipse-temurin:21-jre
# The base image already has curl, which the health check uses
RUN useradd --system --uid 10001 --home-dir /data rctiming \
 && install -d -o rctiming -g rctiming /data
WORKDIR /app
COPY --from=builder /build/app/build/libs/app.jar app.jar
# The database, backups, uploads, logs and the sign-in key all live here; mount a volume on it
ENV RCTIMING_DATA_DIR=/data
VOLUME /data
USER rctiming
EXPOSE 8080 8443
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=12 \
  CMD curl -sf http://localhost:8080/actuator/health | grep -q UP || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
