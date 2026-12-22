FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S coffee && adduser -S coffee -G coffee && apk add --no-cache curl
WORKDIR /app
ARG SERVICE
COPY --chown=coffee:coffee jars/${SERVICE}.jar app.jar
USER coffee
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=45.0 -XX:ActiveProcessorCount=2"
ENTRYPOINT ["java", "-jar", "app.jar"]
