# 食光外卖 foodxg —— 单容器部署镜像
# 阶段 1：编译 Spring Boot 后端（聚合 POM 在嵌套目录 sky-take-out/sky-take-out/ 下）
FROM maven:3.9-eclipse-temurin-11 AS backend
WORKDIR /src
COPY sky-take-out/ ./sky-take-out/
RUN mvn -f sky-take-out/sky-take-out/pom.xml -B -DskipTests package

# 阶段 2：编译管理端与 H5 前端
FROM node:20-alpine AS frontend
WORKDIR /src
COPY admin-web/ ./admin-web/
COPY h5-mall/ ./h5-mall/
RUN cd admin-web && npm ci --no-audit --no-fund && npm run build
RUN cd h5-mall && npm ci --no-audit --no-fund && npm run build

# 阶段 3：运行镜像（内嵌 Redis，免外部依赖）
FROM eclipse-temurin:11-jre

ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    SKY_WEB_ROOT=/app/web/ \
    JAVA_TOOL_OPTIONS="-Xmx256m -XX:MaxMetaspaceSize=160m -XX:+UseSerialGC -XX:MaxDirectMemorySize=64m -Xss512k -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"

RUN apt-get update \
    && apt-get install -y --no-install-recommends redis-server ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r sky && useradd -r -g sky sky

WORKDIR /app

COPY --from=backend /src/sky-take-out/sky-take-out/sky-server/target/sky-server-1.0-SNAPSHOT.jar /app/app.jar
COPY --from=frontend /src/admin-web/dist /app/web/admin
COPY --from=frontend /src/h5-mall/dist /app/web/h5
COPY webapp/docs /app/web/docs
COPY webapp/index.html /app/web/index.html
COPY deploy/entrypoint.sh /app/entrypoint.sh

RUN chmod +x /app/entrypoint.sh && chown -R sky:sky /app

USER sky

EXPOSE 8080
CMD ["/app/entrypoint.sh"]
