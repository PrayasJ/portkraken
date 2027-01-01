#!/usr/bin/env bash
# Signs game fixes and puts them on the server in stats/, so that apps take them without a release.
#   tools/publish-fixes.sh FIXES.json PRIVATE-KEY.pem
# FIXES.json is written like app/src/main/assets/pc-settings-own.json. Make the key once, keep it off this
# repository and safe, and give the app the public half:
#   openssl ecparam -name prime256v1 -genkey -noout -out ~/portkraken-fixes.pem
#   openssl ec -in ~/portkraken-fixes.pem -pubout -outform DER | base64 -w0     # portkraken.fixesKey in gradle.properties
set -euo pipefail
file=${1:?the fixes}
key=${2:?the private key}
here=$(cd "$(dirname "$0")" && pwd)
python3 -I -c 'import json, sys; json.load(open(sys.argv[1]))' "$file"
sql=$(mktemp)
trap 'rm -f "$sql"' EXIT
signature=$(openssl dgst -sha256 -sign "$key" "$file" | base64 -w0)
python3 -I - "$file" "$signature" > "$sql" <<'PY'
import sys
quote = lambda s: "'" + s.replace("'", "''") + "'"
print(f"INSERT INTO fixes (body, signature) VALUES ({quote(open(sys.argv[1], newline='').read())}, {quote(sys.argv[2])});")
PY
cd "$here/../stats" && npx wrangler d1 execute portkraken-stats --remote --yes --file "$sql"
