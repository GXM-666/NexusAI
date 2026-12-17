FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY deploy/maven/settings.xml /root/.m2/settings.xml
COPY nexus-core/ /build/
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /build/nexus-gateway/target/nexus-gateway-0.1.0.jar /app/nexus-gateway.jar
COPY --from=build /build/nexus-core-app/target/nexus-core-app-0.1.0.jar /app/nexus-core.jar
COPY --from=build /build/nexus-model-gateway/target/nexus-model-gateway-0.1.0.jar /app/nexus-model-gateway.jar
COPY plugins/askdata-adapter/nexus-plugin.yaml /app/manifests/askdata-adapter/nexus-plugin.yaml
COPY plugins/askkb-adapter/nexus-plugin.yaml /app/manifests/askkb-adapter/nexus-plugin.yaml
COPY plugins/mock-adapter/nexus-plugin.yaml /app/manifests/mock-adapter/nexus-plugin.yaml
EXPOSE 8080 8081 8082
