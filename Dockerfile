# syntax=docker/dockerfile:1

# ---- Build: compile the app into a single jar ----
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src

# Gradle wrapper and build files first, so this layer is reused when only the code changes
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew

COPY src src
# The cache mount keeps downloaded dependencies between builds (tests run separately: sh ./gradlew test)
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew bootJar --no-daemon --quiet \
 && cp build/libs/*.jar app.jar

# Split the jar into layers: libraries rarely change, so rebuilt images only ship the app layer
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted


# ---- Java runtime: only the JDK modules the app needs ----
FROM eclipse-temurin:21-jdk-alpine AS jre
COPY --from=build /src/extracted/dependencies/lib /deps
COPY --from=build /src/extracted/application/app.jar /app.jar

# jdeps finds the modules the libraries use. The extras are loaded at runtime, so jdeps can't see them:
# jdk.crypto.ec (HTTPS to Discord/Cloudflare), jdk.zipfs, jdk.charsets, jdk.management
RUN MODULES="$(jdeps --ignore-missing-deps --print-module-deps --multi-release 21 \
        --recursive --class-path '/deps/*' /app.jar)" \
 && echo "Java modules: $MODULES" \
 && jlink --add-modules "$MODULES,jdk.crypto.ec,jdk.zipfs,jdk.charsets,jdk.management" \
        --strip-debug --no-man-pages --no-header-files --compress=zip-6 \
        --output /jre


# ---- Run: Alpine + the trimmed runtime, non-root user ----
FROM alpine:3.22
ENV JAVA_HOME=/opt/java \
    PATH="/opt/java/bin:$PATH" \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

RUN addgroup -S spring && adduser -S -G spring -H spring
COPY --from=jre /jre /opt/java

WORKDIR /app
COPY --from=build /src/extracted/dependencies/ ./
COPY --from=build /src/extracted/spring-boot-loader/ ./
COPY --from=build /src/extracted/snapshot-dependencies/ ./
COPY --from=build /src/extracted/application/ ./

USER spring:spring
EXPOSE 8080

# Secrets are not baked into the image; pass them at run time, e.g. --env-file .env
ENTRYPOINT ["java", "-jar", "app.jar"]
