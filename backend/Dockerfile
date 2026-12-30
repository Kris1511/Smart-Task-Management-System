# One image per service from one file:
#   docker build --build-arg SERVICE=auth-service -t taskflow/auth-service backend
# The first stage builds all of them and does not depend on SERVICE, so Docker runs it once for the five images.

FROM eclipse-temurin:17.0.21.1_2-jdk-alpine-3.24 AS build
WORKDIR /src
COPY . .
# The tests need Docker themselves; they run before the images are built (./mvnw verify).
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -ntp -q -Dmaven.test.skip=true package

FROM build AS unpack
ARG SERVICE
# In layers, so that a code change replaces a few hundred kB of the image and not all the libraries.
RUN cp "$SERVICE"/target/"$SERVICE"-*.jar /app.jar && java -Djarmode=tools -jar /app.jar extract --layers --destination /unpacked

FROM eclipse-temurin:17.0.21.1_2-jre-alpine-3.24
# Security updates that are newer than the base image.
RUN apk upgrade --no-cache
# For uploaded files. A new Docker volume takes over the owner of the folder it is mounted on.
RUN mkdir /files && chown 10001:10001 /files
WORKDIR /app
COPY --from=unpack /unpacked/dependencies/ ./
COPY --from=unpack /unpacked/spring-boot-loader/ ./
COPY --from=unpack /unpacked/snapshot-dependencies/ ./
COPY --from=unpack /unpacked/application/ ./
USER 10001:10001
# Every setting comes from the environment; a missing one stops the start (application-prod.yml).
ENV SPRING_PROFILES_ACTIVE=prod
# The heap gets 40% of the container's memory limit. Everything else Java needs is about 200 MB for a service.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=40", "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
