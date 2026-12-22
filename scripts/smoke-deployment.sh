#!/usr/bin/env bash
set -euo pipefail

base="${1%/}"
expected_tag="${2:-}"
if [[ -n "$expected_tag" && ! "$expected_tag" =~ ^[0-9a-f]{40}$ ]]; then
    echo "Invalid expected release tag" >&2
    exit 1
fi

curl_args=(--silent --show-error --max-time 15 --retry 2 --retry-delay 2 --retry-connrefused)

get() {
    curl "${curl_args[@]}" --fail "$base$1"
}

expect_status() {
    local path="$1" expected="$2" actual
    shift 2
    actual="$(curl "${curl_args[@]}" --output /dev/null --write-out '%{http_code}' "$@" "$base$path")"
    if [[ "$actual" != "$expected" ]]; then
        echo "FAIL $path: expected HTTP $expected, got $actual" >&2
        return 1
    fi
    echo "PASS $path (HTTP $actual)"
}

asset="$(get / | python3 -c '
import sys
from html.parser import HTMLParser

class Scripts(HTMLParser):
    asset = None
    def handle_starttag(self, tag, attrs):
        attributes = dict(attrs)
        src = attributes.get("src", "")
        if tag == "script" and attributes.get("type") == "module" and src.startswith("/assets/"):
            self.asset = src

parser = Scripts()
parser.feed(sys.stdin.read())
if not parser.asset:
    sys.exit("Frontend entry script not found")
print(parser.asset)
')"
echo "PASS / (frontend HTML)"
expect_status "$asset" 200

if [[ -n "$expected_tag" ]]; then
    get /release.json | python3 -c '
import json, sys
actual = json.load(sys.stdin).get("commit")
if actual != sys.argv[1]:
    sys.exit(f"Expected release {sys.argv[1]}, got {actual}")
' "$expected_tag"
    echo "PASS /release.json ($expected_tag)"
fi

for path in /health /health/services/{identity,catalog,cart,order,payment,chatbot}; do
    get "$path" | python3 -c 'import json, sys; sys.exit(0 if json.load(sys.stdin).get("status") == "UP" else 1)'
    echo "PASS $path (UP)"
done

expect_status /api/auth/turnstile/config 200
expect_status /api/categories 200
expect_status /api/users 401
expect_status /api/categories 401 -H 'Authorization: Bearer invalid-smoke-token'
expect_status /api/payments/internal/reserved 403
expect_status /api/orders/webhook/reserved 403
