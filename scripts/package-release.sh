#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$1" && pwd)"
tag="$2"
[[ "$tag" =~ ^[0-9a-f]{40}$ ]]
mkdir -p "$3"
output="$(cd "$3" && pwd)"

for service in identity catalog cart order payment chatbot; do
    test -s "$root/jars/${service}-service.jar"
done
test -s "$root/web/index.html"

printf '%s\n' "$tag" > "$root/RELEASE_TAG"
printf '{"commit":"%s"}\n' "$tag" > "$root/web/release.json"
tar -C "$root" -czf "$output/coffee-release.tar.gz" \
    RELEASE_TAG compose.yml compose.prod.yml infra jars web scripts/smoke-deployment.sh
(
    cd "$output"
    sha256sum coffee-release.tar.gz > coffee-release.tar.gz.sha256
)
