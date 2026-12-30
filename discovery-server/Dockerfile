FROM eclipse-temurin:21-jre
WORKDIR /app
COPY discovery-server/target/*.jar app.jar
EXPOSE 8761
ENTRYPOINT ["java","-jar","/app/app.jar"]
