# Containerized backend for HTTPS demo. Existing Maven workflow SHOULD still works locally but if i broke it just DM me
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 --shell /usr/sbin/nologin minisiem
COPY --from=build /build/target/mini-siem-0.0.1-SNAPSHOT.jar /app/mini-siem.jar
USER minisiem
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/mini-siem.jar"]
