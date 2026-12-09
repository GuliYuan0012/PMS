# ============================================================
# 三阶段构建：前端 → 后端打包 → 运行时
# ============================================================

# ---------- Stage 1：构建 Vue 前端 ----------
FROM node:20-slim AS frontend
WORKDIR /app/frontend
# 先只拷贝依赖清单，利用 Docker 层缓存（package.json 不变就不重装）
COPY frontend/package*.json ./
# 使用国内镜像加速；生产可改回官方源
RUN npm ci --registry=https://registry.npmmirror.com --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# ---------- Stage 2：打包 Spring Boot JAR ----------
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /app
# 先拷 pom，预热依赖缓存
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
# 把前端产物放进 static/，由 Spring Boot 直接托管
COPY --from=frontend /app/frontend/dist ./src/main/resources/static
RUN mvn -B -q clean package -DskipTests

# ---------- Stage 3：运行时镜像 ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# 非 root 用户运行，降低容器逃逸风险
RUN useradd -r -u 1001 appuser \
    && mkdir -p /app/uploads \
    && chown -R appuser:appuser /app
COPY --from=builder /app/target/*.jar app.jar
USER appuser
EXPOSE 8080
# 上传目录挂载点（compose 里用数据卷持久化）
VOLUME ["/app/uploads"]
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=Asia/Shanghai", "-jar", "app.jar"]