FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY hadoop-job/pom.xml hadoop-job/pom.xml
COPY redis-load/pom.xml redis-load/pom.xml
COPY hadoop-job/src hadoop-job/src
COPY redis-load/src redis-load/src
RUN --mount=type=cache,id=highload-hw3-maven,target=/root/.m2,sharing=locked mvn -B -ntp package

FROM apache/hadoop:3.5.0 AS hadoop-init
COPY hadoop-job/conf/ /opt/hadoop/etc/hadoop/
COPY hadoop-job/bin/hadoop-lab.sh /opt/hw3/
COPY --from=build /build/hadoop-job/target/hadoop-job.jar /opt/hw3/
ENTRYPOINT ["/usr/local/bin/dumb-init", "--", "bash", "/opt/hw3/hadoop-lab.sh"]
CMD ["seed"]

FROM eclipse-temurin:17-jre AS redis-load
COPY --from=build /build/redis-load/target/redis-load.jar /opt/hw3/
ENTRYPOINT ["java", "-jar", "/opt/hw3/redis-load.jar"]
