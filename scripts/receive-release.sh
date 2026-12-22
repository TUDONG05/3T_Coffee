#!/usr/bin/env bash
set -euo pipefail
umask 077

root="$(cd "$1" && pwd)"
state="$root/.deploy"
mkdir -p "$state/releases"
exec 9>"$state/deploy.lock"
flock -x 9

release="$(mktemp -d "$state/releases/release.XXXXXXXX")"
trap 'rm -rf -- "$release"' EXIT
tar -xzf - -C "$release"

tag="$(cat "$release/RELEASE_TAG")"
[[ "$tag" =~ ^[0-9a-f]{40}$ ]]
test -f "$root/.env"

compose() {
    local directory="$1"
    shift
    RELEASE_TAG="$(cat "$directory/RELEASE_TAG")" docker compose \
        --project-name threet-coffee --project-directory "$directory" \
        --env-file "$root/.env" \
        -f "$directory/compose.yml" -f "$directory/compose.prod.yml" "$@"
}

smoke() {
    local directory="$1"
    local base=http://127.0.0.1:8183
    # Releases created by the pipeline carry the shared smoke check and commit marker.
    # Keep the original check for older rollback releases.
    if [[ -f "$directory/scripts/smoke-deployment.sh" ]]; then
        bash "$directory/scripts/smoke-deployment.sh" "$base" "$(cat "$directory/RELEASE_TAG")"
        return
    fi
    curl --fail --silent --show-error --max-time 15 "$base/" | grep -i '<html' >/dev/null || return 1
    for path in health health/services/{identity,catalog,cart,order,payment,chatbot}; do
        curl --fail --silent --show-error --max-time 15 "$base/$path" |
            python3 -c 'import json, sys; assert json.load(sys.stdin)["status"] == "UP"' || return 1
        echo "PASS /$path"
    done
    for path in api/payments/internal/reserved api/orders/webhook/reserved; do
        [[ "$(curl --silent --show-error --max-time 15 --output /dev/null --write-out '%{http_code}' "$base/$path")" == 403 ]] || return 1
        echo "PASS /$path (403)"
    done
}

start_release() {
    local directory="$1"
    # Limit concurrent JVM cold starts on the VPS.
    compose "$directory" up -d --no-build --wait --wait-timeout 600 identity-service catalog-service &&
        compose "$directory" up -d --no-build --wait --wait-timeout 600 cart-service order-service &&
        compose "$directory" up -d --no-build --wait --wait-timeout 600 payment-service chatbot-service &&
        compose "$directory" up -d --no-build --wait --wait-timeout 600
}

compose "$release" config --quiet
compose "$release" --parallel 2 build

# Keep the release files available for the gateway bind mount, including on failure.
trap - EXIT
previous="$(readlink -f "$state/current" || true)"
obsolete="$(readlink -f "$state/previous" || true)"

if start_release "$release" && smoke "$release"; then
    ln -sfn "$release" "$state/current"
    if [[ -n "$previous" && -d "$previous" && "$previous" != "$release" ]]; then
        ln -sfn "$previous" "$state/previous"
    fi
    if [[ "$obsolete" == "$state/releases/"* && -d "$obsolete" && "$obsolete" != "$previous" ]]; then
        old_tag="$(cat "$obsolete/RELEASE_TAG")"
        previous_tag="$(cat "$previous/RELEASE_TAG")"
        if [[ "$old_tag" != "$tag" && "$old_tag" != "$previous_tag" ]]; then
            for service in identity-service catalog-service cart-service order-service payment-service chatbot-service frontend; do
                docker image rm "threet-coffee-$service:$old_tag" || true
            done
        fi
        rm -rf -- "$obsolete"
    fi
    echo "Deployed $tag successfully."
else
    compose "$release" ps || true
    if [[ -n "$previous" && -f "$previous/RELEASE_TAG" ]]; then
        echo "Restoring previous release."
        if start_release "$previous" && smoke "$previous"; then
            echo "Restored previous release $(cat "$previous/RELEASE_TAG")."
        else
            echo "Rollback failed; retaining both release directories for recovery." >&2
        fi
    fi
    exit 1
fi
