# One container for hosts that run only one: the API also serves the site. Docker Compose uses the separate images instead.
FROM node:26-alpine AS site
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
ARG VITE_MEDIA=""
RUN npm run build:api && if [ -n "$VITE_MEDIA" ]; then rm -r dist-api/film; fi

FROM maven:3-eclipse-temurin-25 AS api
WORKDIR /src
COPY backend/pom.xml .
RUN mvn -q -B dependency:go-offline
COPY backend/src src
RUN mvn -q -B -DskipTests package && java -Djarmode=tools -jar target/revival-api-*.jar extract --destination /app --application-filename app.jar

FROM eclipse-temurin:25-jre-alpine
RUN adduser -D -H app
WORKDIR /app
COPY --from=api /app /app
COPY --from=site /src/dist-api /site
ENV SITE_DIR=/site FORWARD_HEADERS=native
# Sized for 512 MB and a fraction of a CPU. A fixed heap, because the cache below only loads into the heap size it was made with.
ENV JAVA_TOOL_OPTIONS="-XX:+UseSerialGC -Xms96m -Xmx224m -XX:MaxMetaspaceSize=160m -XX:ReservedCodeCacheSize=48m -Xss512k -XX:TieredStopAtLevel=1"
# Start once without a database and keep the loaded classes, so that a sleeping instance wakes in about half the time.
RUN java -XX:AOTCacheOutput=/app/app.aot -Dspring.context.exit=onRefresh -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
      -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
      -Drevival.demo.guest=true -Drevival.demo.samples=true -jar app.jar && test -s /app/app.aot
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:AOTCache=/app/app.aot", "-jar", "app.jar"]
