FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
# Charts and Dashboard are commercial Vaadin components. With vaadin.commercialWithBanner, the production build works
# without a license and the application shows Vaadin's commercial banner.
RUN mvn -B -ntp -Pproduction -DskipTests -Dvaadin.commercialWithBanner=true package

FROM eclipse-temurin:21-jre
COPY --from=build /src/target/*.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
