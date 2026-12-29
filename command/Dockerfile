FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /code
COPY pom.xml .
COPY src src
RUN mvn -B verify

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=build /code/target/orderflow-1.0.0.jar app.jar
ENV SPRING_PROFILES_ACTIVE=command
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-Xmx192m","-jar","app.jar"]
