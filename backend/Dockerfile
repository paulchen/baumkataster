FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY gradle gradle
COPY --chmod=755 gradlew .
COPY settings.gradle.kts build.gradle.kts .
COPY src/main src/main
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build --chmod=444 /workspace/build/libs/baumkataster.jar app.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]
