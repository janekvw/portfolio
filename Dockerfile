# syntax=docker/dockerfile:1

# Step 1: build the application. This stage has the full JDK and is thrown away afterwards.
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# CI already checked the formatting and ran the tests. The mount keeps downloads between builds.
RUN --mount=type=cache,target=/root/.m2 \
    bash ./mvnw --batch-mode --no-transfer-progress -DskipTests -Dspotless.check.skip=true package \
    && mv target/*.jar application.jar
# Split the application into parts that change rarely (libraries) and often (our own code).
RUN java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# Step 2: the image that runs on the server, with only Java and the application.
FROM eclipse-temurin:21-jre-noble AS runtime
WORKDIR /app
# Not root, so a hacked application cannot change the rest of the container.
RUN useradd --system --uid 1001 --no-create-home app \
    && mkdir -p /data/uploads && chown app /data/uploads
# From rarely to often changed: a new version usually only replaces the last part.
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
ENV MEDIA_STORAGE_DIRECTORY=/data/uploads
USER app
EXPOSE 8080
# Java may use half of the container's memory for its objects; it needs the rest itself.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-jar", "application.jar"]
