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
    local base=http://127.0.0.1:8183
    curl --fail --silent --show-error --max-time 15 "$base/" | grep -i '<html' >/dev/null
    for path in health health/services/{identity,catalog,cart,order,payment,chatbot}; do
        curl --fail --silent --show-error --max-time 15 "$base/$path" |
            python3 -c 'import json, sys; assert json.load(sys.stdin)["status"] == "UP"'
        echo "PASS /$path"
    done
    for path in api/payments/internal/reserved api/orders/webhook/reserved; do
        [[ "$(curl --silent --show-error --max-time 15 --output /dev/null --write-out '%{http_code}' "$base/$path")" == 403 ]]
        echo "PASS /$path (403)"
    done
}

compose "$release" config --quiet
compose "$release" --parallel 2 build

# Keep the release files available for the gateway bind mount, including on failure.
trap - EXIT
previous="$(readlink -f "$state/current" || true)"
obsolete="$(readlink -f "$state/previous" || true)"

if compose "$release" up -d --no-build --wait --wait-timeout 600 && smoke; then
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
    compose "$release" ps
    if [[ -n "$previous" && -f "$previous/RELEASE_TAG" ]]; then
        echo "Restoring previous release."
        compose "$previous" up -d --no-build --wait --wait-timeout 600
        smoke
    fi
    exit 1
fi
