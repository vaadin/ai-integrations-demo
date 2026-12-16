# Runs the demo on a machine that has Docker but no Java or Maven. The first stage builds the application in
# production mode. The second stage runs the jar, as described in Vaadin's Docker guide.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src src
# Charts and Dashboard are commercial Vaadin components, and a production build with them needs a Vaadin license.
# With vaadin.commercialWithBanner, the build works without a license and the application shows Vaadin's commercial
# banner.
RUN mvn -B -ntp -Pproduction -DskipTests -Dvaadin.commercialWithBanner=true package

FROM eclipse-temurin:21-jre
COPY --from=build /src/target/*.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
