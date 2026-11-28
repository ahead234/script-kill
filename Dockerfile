# 实验五：JavaEE8 应用容器化
# 基础镜像固定 Tomcat 9（javax.* 命名空间），不使用 Tomcat 10+ / Jakarta EE 9+
FROM tomcat:9.0-jdk8-temurin

LABEL org.opencontainers.image.title="script-booking-system" \
      org.opencontainers.image.description="剧本杀场次管理与预约系统（JavaEE8 + Tomcat9 + MySQL8）" \
      org.opencontainers.image.version="1.0"

ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    CATALINA_OPTS="-Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"

# 官方镜像自带 ROOT 示例应用，清掉后把本应用部署为根应用
RUN rm -rf /usr/local/tomcat/webapps/*

# WAR 由 Maven 在本机构建（见 DEPLOY.md 第 2 步），镜像只负责运行
COPY target/script-booking-system.war /usr/local/tomcat/webapps/ROOT.war

EXPOSE 8080

# 前台运行，容器日志直接进 docker logs
CMD ["catalina.sh", "run"]
