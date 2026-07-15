FROM gradle:8.8-jdk17 AS build
WORKDIR /home/gradle/project
COPY --chown=gradle:gradle build.gradle.kts settings.gradle.kts ./
COPY --chown=gradle:gradle src ./src
RUN gradle installDist --no-daemon

FROM eclipse-temurin:17-jre
WORKDIR /app
ENV PORT=8000
COPY --from=build /home/gradle/project/build/install/women-safety-eps-backend ./backend-app
EXPOSE 8000
CMD ["./backend-app/bin/women-safety-eps-backend"]
