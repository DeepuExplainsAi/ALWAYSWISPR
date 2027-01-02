#!/bin/sh
# Point README's one-click downloads at a new stable release: scripts/readme-links.sh 5.10.3
v=${1:?version, e.g. 5.10.3}
sed -i -E "/releases\/download\//{s/(download\/v|Keyboard-v|Wispr-v|Orb-v|Always-Wispr-)[0-9]+\.[0-9]+\.[0-9]+/\1$v/g}" "$(dirname "$0")/../README.md"
