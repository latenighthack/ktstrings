#!/usr/bin/env bash
# Resolves the build's Gradle plugins before the real CI steps run, retrying on failure.
#
# On some hosted runners a plugin repository request fails now and then, and Gradle reports that only as
# "Plugin ... was not found". This script runs `gradlew help` for each project directory given (default: the root
# build) up to four times, waiting 1, 2 and 3 minutes between attempts. After a failed attempt it prints the repository errors from Gradle's info log and the HTTP
# status each plugin repository returns for the vanniktech plugin's POM, then retries with --refresh-dependencies so
# a cached failure is not reused. Once resolution succeeds, later Gradle steps use the cached plugins.
set -uo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
projects=("$@")
[ ${#projects[@]} -eq 0 ] && projects=(.)
marker=com/vanniktech/maven/publish/com.vanniktech.maven.publish.gradle.plugin/0.36.0/com.vanniktech.maven.publish.gradle.plugin-0.36.0.pom

for project in "${projects[@]}"; do
  refresh=()
  for attempt in 1 2 3 4; do
    log="$(mktemp)"
    if "$root/gradlew" -p "$root/$project" help --console=plain --info ${refresh[@]+"${refresh[@]}"} >"$log" 2>&1; then
      echo "Resolved the plugins for '$project' on attempt $attempt."
      rm -f "$log"
      continue 2
    fi
    echo "::warning::Plugin resolution for '$project' failed on attempt $attempt."
    grep -E "What went wrong|was not found|Could not (GET|HEAD|resolve)|Received status code|status code|Connect|timed out|SSL|refused" "$log" | head -40
    for base in https://dl.google.com/dl/android/maven2 https://plugins.gradle.org/m2 https://repo.maven.apache.org/maven2; do
      status="$(curl -sSL --max-time 30 -o /dev/null -w '%{http_code}' "$base/$marker" 2>&1 || true)"
      echo "  $base -> $status"
    done
    rm -f "$log"
    refresh=(--refresh-dependencies)
    # A repository that rate-limits (HTTP 429) needs minutes, not seconds, before it answers again.
    [ "$attempt" -lt 4 ] && sleep $((attempt * 60))
  done
  echo "::error::Could not resolve the plugins for '$project' after 4 attempts."
  exit 1
done
