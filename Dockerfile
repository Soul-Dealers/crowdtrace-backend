FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /build

COPY pom.xml ops/maven-mirror.xml ./
RUN mvn -B -s maven-mirror.xml dependency:go-offline

COPY src ./src
RUN mvn -B -s maven-mirror.xml package -DskipTests

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=builder /build/target/lastseen-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
