FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /build

COPY pom.xml .
# Maven Central sometimes refuses GitHub's runners, which failed the whole build.
RUN for i in 1 2 3 4; do mvn -B dependency:go-offline && exit 0; sleep $((i * 10)); done; exit 1

COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=builder /build/target/lastseen-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
