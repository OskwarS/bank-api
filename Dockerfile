# Stage 1: build the jar with the full JDK. Tests are not run here: they need Docker
# (Testcontainers) and run in CI instead.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
# Dependencies first, so this layer is cached until pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package && cp target/bank-api-*.jar app.jar

# Stage 2: only the JRE and the jar, run as a non-root user.
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /workspace/app.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
