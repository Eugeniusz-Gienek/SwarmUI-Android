#!/bin/bash
# Starts a real SwarmUI for the tests, the way people have it at home: behind nginx, with https from a root CA of one's own and a
# password. ComfyUI is the only thing that's pretended.
#
#   tools/test-server/start.sh <folder>     (needs git, dotnet, nginx, openssl, python3 with aiohttp, numpy and pillow)
#
# Ports: 7801 SwarmUI itself, 8443 https with password and websockets, 8444 https without websockets,
#        8445 https with a certificate for another name, 8080 redirects to 8443,
#        8081 http with password, 8082 http with an account of SwarmUI, 8448 https that redirects to 8081,
#        8083 files to download
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$1"; dir=$(cd "$1" && pwd)
commit=$(cat "$here/swarmui-commit")
swarm="$dir/SwarmUI"

if [ ! -d "$swarm/.git" ]; then
    git init -q "$swarm"
    git -C "$swarm" fetch -q --depth 1 https://github.com/mcmonkeyprojects/SwarmUI "$commit"
    git -C "$swarm" checkout -q FETCH_HEAD
fi
if [ ! -x "$swarm/src/bin/live_release/SwarmUI" ]; then
    (cd "$swarm" && dotnet build src/SwarmUI.csproj --configuration Release -o src/bin/live_release | tail -n 3)
fi
mkdir -p "$swarm/Data"
cat > "$swarm/Data/Settings.fds" <<FDS
IsInstalled: true
InstallDate: 2026-01-01
InstallVersion: 0.9.8.4
LaunchMode: none
Network:
	Host: 0.0.0.0
	Port: 7801
FDS
cat > "$swarm/Data/Backends.fds" <<FDS
0:
	type: comfyui_api
	title: Pretend ComfyUI
	enabled: true
	settings:
		Address: http://127.0.0.1:8188
		AllowIdle: false
		OverQueue: 1
FDS
(cd "$here" && python3 models.py "$swarm")

# The root CA and what it signs
cd "$dir"
if [ ! -f ca.pem ]; then
    openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 3650 -subj "/CN=Home Root CA/O=Home" -addext basicConstraints=critical,CA:true 2> /dev/null
    sign() {
        openssl req -newkey rsa:2048 -nodes -keyout "$1.key" -out "$1.csr" -subj "/CN=$2" 2> /dev/null
        openssl x509 -req -in "$1.csr" -CA ca.pem -CAkey ca.key -CAcreateserial -out "$1.pem" -days 3650 -extfile <(printf 'subjectAltName=%s' "$3") 2> /dev/null
    }
    sign good swarm.home "DNS:swarm.home,DNS:localhost,IP:127.0.0.1,IP:10.0.2.2"
    sign other other.home "DNS:other.home"
    printf 'windy:%s\n' "$(openssl passwd -apr1 'demo pass')" > htpasswd
fi
mkdir -p nginx
sed "s#DIR#$dir#g" "$here/nginx.conf" > nginx.conf

python3 "$here/comfy.py" 8188 "${STEP:-0.12}" "$swarm/Models" > comfy.log 2>&1 &
nginx -p "$dir/nginx" -c "$dir/nginx.conf" 2>&1 | grep -v "error.log" || true
(cd "$swarm" && exec ./src/bin/live_release/SwarmUI --launch_mode none --loglevel info) > swarm.log 2>&1 &
for try in $(seq 1 90); do
    sleep 1
    session=$(curl -s -m 5 -H 'Content-Type: application/json' -d '{}' http://127.0.0.1:7801/API/GetNewSession | sed -n 's/.*"session_id":"\([^"]*\)".*/\1/p') || true
    [ -n "$session" ] || continue
    status=$(curl -s -m 5 -H 'Content-Type: application/json' -d "{\"session_id\":\"$session\"}" http://127.0.0.1:7801/API/GetCurrentStatus) || true
    case "$status" in *'"status":"running"'*) ready=yes; break ;; esac
done
[ -n "${ready:-}" ] || { echo "SwarmUI doesn't start"; tail -n 60 swarm.log; tail -n 20 comfy.log; exit 1; }

# Accounts: who comes through port 8446 has to log in as Tester. Everybody else counts as somebody at the computer itself
hash() { printf 'swarmclientpw:%s:%s' "$1" "$2" | sha256sum | cut -d' ' -f1; }
ask() {
    answer=$(curl -s -m 10 -H 'Content-Type: application/json' -d "{\"session_id\":\"$session\",$2}" "http://127.0.0.1:7801/API/$1")
    case "$answer" in *'"success":true'*) ;; *) case "$answer" in *"already exists"*) ;; *) echo "$1: $answer"; exit 1 ;; esac ;; esac
}
ask AdminSetUserPassword "\"name\":\"local\",\"password\":\"$(hash local 'only for tests')\""
ask AdminAddUser "\"name\":\"Tester\",\"password\":\"$(hash Tester 'open sesame')\",\"role\":\"user\""
ask ChangeServerSettings '"settings":{"UserAuthorization.AuthorizationRequired":true}'
echo "SwarmUI is ready after $try s"
