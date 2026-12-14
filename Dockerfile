# syntax=docker/dockerfile:1.7
# -----------------------------------------------------------------------------
#  ParkingManager — multi-stage build
#
#  Stage 1 (builder): runs mvn package to produce the app jar. Maven cache is
#  mounted so repeat builds don't re-download the whole repo.
#
#  Stage 2 (runtime): slim JRE + tzdata (Africa/Kigali) + curl (debugging). JVM
#  flags are container-aware + G1 + CDS + string-dedup for a payable footprint
#  on the target VM.
# -----------------------------------------------------------------------------

############################
# Stage 1 — builder
############################
# Use a base that already has Maven installed so cross-arch builds under QEMU
# don't trip over the mvn-wrapper's tar-extract of a fresh Maven distribution
# (qemu-user-static doesn't implement every syscall tar wants, intermittent
# "Function not implemented" failures on arm64 hosts building amd64 images).
FROM maven:3-eclipse-temurin-25 AS builder
WORKDIR /src

# Pre-copy the poms first so Maven can hydrate the cache without invalidating
# every source edit. We no longer need the wrapper — base image has `mvn`.
COPY pom.xml .
COPY utilities/pom.xml                utilities/
COPY database/pom.xml                 database/
COPY cache/pom.xml                    cache/
COPY messagebroker/pom.xml            messagebroker/
COPY identity-util/pom.xml            identity-util/
COPY identity_provider/pom.xml        identity_provider/
COPY tariff/pom.xml                   tariff/
COPY integration-util/pom.xml         integration-util/
COPY integrations/pom.xml             integrations/
COPY notification-util/pom.xml        notification-util/
COPY notification/pom.xml             notification/
COPY payment-util/pom.xml             payment-util/
COPY parking_operations/pom.xml       parking_operations/
COPY payment/pom.xml                  payment/
COPY location/pom.xml                 location/
COPY marketplace-util/pom.xml         marketplace-util/
COPY marketplace/pom.xml              marketplace/
COPY filemanager/pom.xml              filemanager/
COPY application/pom.xml              application/

RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -B -DskipTests dependency:go-offline

# Now bring the sources in and build.
COPY utilities/src                utilities/src
COPY database/src                 database/src
COPY cache/src                    cache/src
COPY messagebroker/src            messagebroker/src
COPY identity-util/src            identity-util/src
COPY identity_provider/src        identity_provider/src
COPY tariff/src                   tariff/src
COPY integration-util/src         integration-util/src
COPY integrations/src             integrations/src
COPY notification-util/src        notification-util/src
COPY notification/src             notification/src
COPY payment-util/src             payment-util/src
COPY parking_operations/src       parking_operations/src
COPY payment/src                  payment/src
COPY location/src                 location/src
COPY marketplace-util/src         marketplace-util/src
COPY marketplace/src              marketplace/src
COPY filemanager/src              filemanager/src
COPY application/src              application/src

RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -B -DskipTests package \
 && cp application/target/application-*.jar /src/app.jar \
 && java -Djarmode=tools -jar /src/app.jar extract --layers --destination /src/layers

############################
# Stage 2 — runtime
############################
FROM eclipse-temurin:25-jre-noble AS runtime

# tzdata + curl. tzdata gives us `/usr/share/zoneinfo/Africa/Kigali`; curl is
# invaluable in a prod box when something's misbehaving.
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
        tzdata \
        curl \
        ca-certificates \
 && rm -rf /var/lib/apt/lists/*

ENV TZ=Africa/Kigali
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

# Non-root user.
RUN groupadd -r app && useradd -r -g app -m -d /home/app -s /bin/sh app

# Pre-create the filemanager storage dir with app:app ownership so the named volume
# (declared in docker-compose.yml) inherits the right owner on first mount — without
# this the fresh volume comes up root:root 755 and the app can't write to it.
RUN mkdir -p /var/lib/parkingmanager/files/_tmp \
    && chown -R app:app /var/lib/parkingmanager

WORKDIR /opt/app
USER app

# Copy Spring Boot layered jar — classpath order matters (deps first, app last).
COPY --from=builder --chown=app:app /src/layers/dependencies/            ./
COPY --from=builder --chown=app:app /src/layers/spring-boot-loader/      ./
COPY --from=builder --chown=app:app /src/layers/snapshot-dependencies/   ./
COPY --from=builder --chown=app:app /src/layers/application/             ./

# JVM tuning
#  - UseContainerSupport + MaxRAMPercentage lets the JVM scale with the cgroup limit
#    rather than the host; set it a touch below 100% so native code + direct buffers
#    have room.
#  - G1GC is the default for modern JDKs; -XX:+UseStringDeduplication saves heap on
#    the kind of workload we have (lots of JSON strings).
#  - ExitOnOutOfMemoryError makes the container crash on OOM so the orchestrator
#    can restart it — safer than lurching on in a broken state.
#  - Virtual threads: already default on JDK 25, no flag needed; we just make sure
#    no preview-feature flags disable it.
#  - Jackson JsonParser.Feature.INCLUDE_SOURCE_IN_LOCATION off by default; we set
#    the Netty resolver DNS flag to silence the macOS warning in logs (no-op on Linux).
ENV JAVA_TOOL_OPTIONS="\
 -XX:+UseContainerSupport \
 -XX:MaxRAMPercentage=75.0 \
 -XX:InitialRAMPercentage=50.0 \
 -XX:+UseG1GC \
 -XX:+UseStringDeduplication \
 -XX:+ExitOnOutOfMemoryError \
 -XX:+HeapDumpOnOutOfMemoryError \
 -XX:HeapDumpPath=/tmp \
 -XX:+AlwaysActAsServerClassMachine \
 -Dfile.encoding=UTF-8 \
 -Duser.timezone=Africa/Kigali \
 -Djava.security.egd=file:/dev/./urandom \
 -Dspring.output.ansi.enabled=NEVER"
# Note: we deliberately keep Spring's default OSIV (Open Session In View) on.
# Disabling it uncovered a latent lazy-serialization on the park-out response
# path (ParkingLog → UserSession proxy serialized after the TX closed). Revisit
# once those lazy fields are eagerly loaded or @JsonIgnore'd.

# Spring Boot settings exposed via env, with safe prod defaults. All the business
# knobs live in the compose file / orchestrator env.
ENV APPLICATION_SERVER_PORT=9099 \
    MANAGEMENT_SERVER_PORT=9199 \
    APPLICATION_SERVICE_CONTEXT=/parkingManager \
    SPRING_JPA_HIBERNATE_DDL_AUTO=update \
    SPRING_JPA_SHOW_SQL=false \
    SPRING_JPA_PROPERTIES_HIBERNATE_SHOW_SQL=false \
    APPLICATION_LOG_DEBUG_ENABLED=false

EXPOSE 9099 9199

HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
  CMD curl -fsS "http://localhost:${MANAGEMENT_SERVER_PORT:-9199}/management/health" || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
