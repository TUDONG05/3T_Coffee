FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY services ./services
ARG SERVICE
RUN mvn -B -ntp -pl :${SERVICE} -am package -DskipTests && \
    cp services/${SERVICE}/target/${SERVICE}-0.0.1-SNAPSHOT.jar /app.jar

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S coffee && adduser -S coffee -G coffee && apk add --no-cache curl
WORKDIR /app
COPY --from=build --chown=coffee:coffee /app.jar app.jar
USER coffee
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0"
ENTRYPOINT ["java", "-jar", "app.jar"]
