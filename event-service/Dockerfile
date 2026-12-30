FROM eclipse-temurin:21-jre
WORKDIR /app
COPY event-service/target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java","-jar","/app/app.jar"]
