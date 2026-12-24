# dvicheck backend — production image (Day 39). Build context = backend/.
#   docker build -t dvicheck-backend backend
# Tests are NOT run here (two need a live Postgres); CI runs ./mvnw verify instead.

# ---------- build stage ----------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# 1) Wrapper + pom only, so the dependency layer is cached until pom.xml changes
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# 2) Sources, then package
COPY src/ src/
RUN set -e; \
    ./mvnw -B -q -DskipTests package; \
    set -- target/*.jar; \
    if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then echo "expected exactly one executable jar in target/, found: $*" >&2; exit 1; fi; \
    cp "$1" /workspace/app.jar
# (spring-boot-maven-plugin leaves the plain jar as *.jar.original, so *.jar is the single fat jar)

# ---------- runtime stage ----------
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

COPY --from=build --chown=app:app /workspace/app.jar /app/app.jar

USER app

# Heap sized from the container limit; every time-of-day calculation in UTC
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -Duser.timezone=UTC"

# Spring reads PORT (application-prod.yml: server.port=${PORT:8080})
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
