#!/bin/zsh
# auto.sh [clipe] [log]: roda o AutoTest nos clipes preparados (pasta clips no rascunho)
cd ${0:A:h}/..; export ANDROID_HOME=$HOME/Library/Android/sdk
CHUA_AUTO=/private/tmp/claude-502/s/276782414556/scratchpad/clips CHUA_SO=$1 CHUA_LOG=$2 ./gradlew -q :core:test --tests app.chua.core.AutoTest --rerun-tasks -i 2>&1 | grep -E "^ +@@|^ +   |FAIL|^e: " | sed -E 's/^ +(@@|   )/\1/'
