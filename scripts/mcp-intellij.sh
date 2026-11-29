#!/bin/sh
# Starts the stdio-to-SSE proxy for the JetBrains MCP server.
#
# OpenCode spawns this at startup, but IntelliJ may still be booting or installing
# the MCP Server plugin at that moment, and mcp-remote exits fatally on a refused
# connection. Waiting for the listener keeps that race from failing the server.
set -eu

port="${IJ_MCP_PORT:-64342}"
wait_seconds="${IJ_MCP_WAIT_SECONDS:-45}"
project_path="${IJ_MCP_SERVER_PROJECT_PATH:-$(git rev-parse --show-toplevel 2>/dev/null || pwd)}"

waited=0
while ! nc -z 127.0.0.1 "$port" >/dev/null 2>&1; do
  if [ "$waited" -ge "$wait_seconds" ]; then
    printf 'mcp-intellij: nothing listening on 127.0.0.1:%s after %ss\n' "$port" "$wait_seconds" >&2
    exit 1
  fi
  sleep 1
  waited=$((waited + 1))
done

exec npx -y mcp-remote@0.16.1 "http://127.0.0.1:${port}/sse" \
  --allow-http \
  --transport sse-only \
  --header "IJ_MCP_SERVER_PROJECT_PATH:${project_path}"
