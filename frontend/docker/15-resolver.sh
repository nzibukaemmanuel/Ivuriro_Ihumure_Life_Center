#!/bin/sh
# nginx looks the backend up while running (not only at start), so it starts even if the backend is not up yet
# and follows the backend when it moves. Use the same DNS server as the container.
set -eu
ns=$(awk '/^nameserver/ {print $2; exit}' /etc/resolv.conf)
case "$ns" in *:*) ns="[$ns]" ;; esac
echo "resolver $ns valid=10s;" > /etc/nginx/conf.d/00-resolver.conf
