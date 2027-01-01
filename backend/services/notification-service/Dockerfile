FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /src
COPY . .
RUN mvn -q -pl services/notification-service -am -DskipTests package
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/services/notification-service/target/notification-service-1.0.0.jar app.jar
EXPOSE 8086
ENTRYPOINT ["java","-jar","/app/app.jar"]
