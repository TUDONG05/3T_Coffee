#!/usr/bin/env bash
set -euo pipefail

repo="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/bin" "$work/input/jars" "$work/input/web" "$work/input/scripts" "$work/vps"
cp "$repo"/compose{,.prod}.yml "$work/input/"
cp -r "$repo/infra" "$work/input/"
cp "$repo/scripts/smoke-deployment.sh" "$work/input/scripts/"
cp "$repo/.env.example" "$work/vps/.env"
printf 'LOCAL_ONLY=example\n' > "$work/input/.env"
for service in identity catalog cart order payment chatbot; do
    printf 'test jar\n' > "$work/input/jars/${service}-service.jar"
done
printf '<html><script type="module" src="/assets/main.js"></script></html>\n' > "$work/input/web/index.html"

# Simulate the deployment receiver and HTTP responses without allocating containers.
cat > "$work/bin/docker" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
if [[ " $* " == *' up '* ]]; then
    printf '%s\n' "$RELEASE_TAG" > "$ACTIVE_RELEASE"
fi
SH
cat > "$work/bin/curl" <<'SH'
#!/usr/bin/env bash
set -euo pipefail
path="${*: -1}"
tag="$(cat "$ACTIVE_RELEASE")"
if [[ " $* " == *' --write-out '* ]]; then
    case "$path" in
        */api/payments/internal/reserved|*/api/orders/webhook/reserved) printf 403 ;;
        */api/users) printf 401 ;;
        */api/categories)
            if [[ "$*" == *invalid-smoke-token* ]]; then printf 401; else printf 200; fi ;;
        *) printf 200 ;;
    esac
elif [[ "$path" == */release.json ]]; then
    printf '{"commit":"%s"}\n' "$tag"
elif [[ "$path" == */health* ]]; then
    if [[ "$path" == */health/services/order && ( "$tag" == "$FAILED_RELEASE" || "${FAIL_ALL:-0}" == 1 ) ]]; then
        printf '{"status":"DOWN"}\n'
    else
        printf '{"status":"UP"}\n'
    fi
else
    printf '<html><script type="module" src="/assets/main.js"></script></html>\n'
fi
SH
chmod +x "$work/bin/docker" "$work/bin/curl"
export PATH="$work/bin:$PATH"
export ACTIVE_RELEASE="$work/active"
printf -v good '%040d' 1
printf -v bad '%040d' 2
export FAILED_RELEASE="$bad"

bash "$repo/scripts/package-release.sh" "$work/input" "$good" "$work/good"
bash "$repo/scripts/package-release.sh" "$work/input" "$bad" "$work/bad"
for directory in good bad; do
    (cd "$work/$directory" && sha256sum -c coffee-release.tar.gz.sha256)
done
if tar -tzf "$work/good/coffee-release.tar.gz" | grep -E '(^|/)\.env$'; then
    echo "Local environment files must not be packaged" >&2
    exit 1
fi
mkdir "$work/corrupt"
cp "$work/good/"* "$work/corrupt/"
printf 'corrupted' >> "$work/corrupt/coffee-release.tar.gz"
if (cd "$work/corrupt" && sha256sum -c coffee-release.tar.gz.sha256 >/dev/null 2>&1); then
    echo "A modified release must fail its checksum" >&2
    exit 1
fi

bash "$repo/scripts/receive-release.sh" "$work/vps" < "$work/good/coffee-release.tar.gz"
current="$(readlink -f "$work/vps/.deploy/current")"
test "$(cat "$current/RELEASE_TAG")" = "$good"

if bash "$repo/scripts/receive-release.sh" "$work/vps" < "$work/bad/coffee-release.tar.gz" > "$work/rollback.log" 2>&1; then
    echo "A release with a failed readiness check must not succeed" >&2
    exit 1
fi
grep -F "Restored previous release $good." "$work/rollback.log"
test "$(readlink -f "$work/vps/.deploy/current")" = "$current"
test "$(cat "$ACTIVE_RELEASE")" = "$good"

# A legacy rollback target without the shared smoke script must also fail on DOWN.
rm "$current/scripts/smoke-deployment.sh"
if FAIL_ALL=1 bash "$repo/scripts/receive-release.sh" "$work/vps" < "$work/bad/coffee-release.tar.gz" > "$work/legacy.log" 2>&1; then
    echo "A failed legacy rollback must not succeed" >&2
    exit 1
fi
grep -F 'Rollback failed; retaining both release directories for recovery.' "$work/legacy.log"
test "$(readlink -f "$work/vps/.deploy/current")" = "$current"
echo "PASS deployment packaging, readiness failure and rollback"
