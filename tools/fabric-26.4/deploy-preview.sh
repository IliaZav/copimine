#!/bin/bash
# Apply only to the loopback integration service on the production host.
set -euo pipefail
unit=copimine-fabric-preview
root=/var/lib/copimine-fabric-preview
cd "$root"
exec 9>/run/lock/copimine-fabric-preview.lock
flock -n 9
[[ $# == 3 && $1 =~ ^[a-f0-9]{64}$ && $2 =~ ^[a-f0-9]{64}$ && -f $3 ]]
[[ $(systemctl show -p WorkingDirectory --value "$unit") == "$root" ]]
grep -qx 'server-ip=127.0.0.1' server.properties
grep -qx 'server-port=25589' server.properties
grep -qx 'level-name=integration' server.properties
grep -qx 'online-mode=true' server.properties
verify(){ echo "$1  $2" | sha256sum -c -; }
verify "$1" mods/CopiMine.jar
backup=/var/backups/copimine-fabric-preview
install -d -m 700 "$backup"
install -m 600 mods/CopiMine.jar "$backup/$1.jar"
verify "$1" "$backup/$1.jar"
candidate=$(mktemp "$root/.candidate.XXXXXXXX")
trap 'rm -f -- "$candidate"' EXIT
install -m 640 -o "$unit" -g "$unit" "$3" "$candidate"
verify "$2" "$candidate"
boot(){
  systemctl start "$unit" || return 1
  local id
  id=$(systemctl show -p InvocationID --value "$unit")
  [[ -n $id ]] || return 1
  for ((i=0;i<60;i++)); do
    sleep 2
    systemctl is-active --quiet "$unit" || return 1
    if journalctl "_SYSTEMD_INVOCATION_ID=$id" --no-pager -o cat | grep 'COPIMINE_RIFT_READY 26.4' &&
       ss -lntH 'sport = :25589' | grep -F '127.0.0.1'; then
        verify "$1" mods/CopiMine.jar || return 1
        return 0
    fi
  done
  return 1
}
systemctl stop "$unit"
if mv -f "$candidate" mods/CopiMine.jar && boot "$2"; then exit 0; fi
systemctl stop "$unit"
install -m 640 -o "$unit" -g "$unit" "$backup/$1.jar" "$candidate"
verify "$1" "$candidate"
mv -f "$candidate" mods/CopiMine.jar
boot "$1"
exit 1
