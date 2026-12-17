FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY nexus-core/nexus-model-gateway/target/nexus-model-gateway-0.1.0.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]