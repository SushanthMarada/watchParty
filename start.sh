#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p logs

# Start Mongo and Redis only if they aren't already answering
mongosh --quiet --eval 'db.adminCommand({ping:1})' >/dev/null 2>&1 || brew services start mongodb-community
redis-cli ping >/dev/null 2>&1 || brew services start redis

# Install shared-contracts so the services can resolve it
mvn -q -pl shared-contracts -am install -DskipTests

nohup mvn -pl watchparty-core spring-boot:run > logs/core.log 2>&1 &
nohup mvn -pl watchparty-gateway spring-boot:run > logs/gateway.log 2>&1 &
echo "Core: http://localhost:8080  Gateway: http://localhost:8081"
echo "Logs: logs/core.log, logs/gateway.log  Stop: ./stop.sh"
