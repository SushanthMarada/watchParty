#!/usr/bin/env bash
cd "$(dirname "$0")"

# Stop the core (8080) and gateway (8081) services by their listening ports
for port in 8080 8081; do
  pid=$(lsof -tiTCP:$port -sTCP:LISTEN)
  if [ -n "$pid" ]; then kill $pid && echo "Stopped service on :$port"; else echo "Nothing listening on :$port"; fi
done

# Close Redis and Mongo connections by stopping them
brew services stop redis
brew services stop mongodb-community
