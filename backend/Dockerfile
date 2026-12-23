FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew gradlew.bat ./
COPY gradle gradle
COPY settings.gradle.kts build.gradle.kts ./
RUN ./gradlew --no-daemon dependencies
COPY src src
RUN ./gradlew --no-daemon -x test bootJar

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home lodestar
WORKDIR /app
COPY --from=build /app/build/libs/lodestar-api-0.1.0-SNAPSHOT.jar app.jar
USER lodestar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
