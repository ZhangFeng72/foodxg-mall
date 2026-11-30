#!/bin/sh
# 启动内嵌 Redis（缓存/店铺状态用，容器重启即清空，可接受）
set -e
redis-server --port 6379 --save "" --appendonly no --daemonize yes
echo "redis started on 6379"
exec java -jar /app/app.jar
