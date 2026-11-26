FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home lodestar
WORKDIR /app
COPY --from=build /app/target/lodestar-api-0.1.0-SNAPSHOT.jar app.jar
USER lodestar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
