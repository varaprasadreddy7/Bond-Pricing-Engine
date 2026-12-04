FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src src
COPY tests tests
RUN mvn -B -ntp clean package

FROM eclipse-temurin:17.0.13_11-jre-jammy
WORKDIR /app
COPY --from=build /workspace/target/bond-pricing-engine-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar", "--host", "0.0.0.0"]
