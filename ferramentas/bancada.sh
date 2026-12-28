#!/bin/zsh
# bancada.sh [clipe]: roda o AutoTest em cada clipe preparado (CHUA_CLIPES), dois por vez, sem o Gradle. Antes: ./gradlew :core:testClasses. Com CHUA_LOG=1, o log de cada um fica em clipe.log.
cd ${0:A:h}/..; G=$HOME/.gradle/caches/modules-2/files-2.1
CP=core/build/classes/kotlin/main:core/build/classes/kotlin/test
for j in kotlin-stdlib-2 junit-4 hamcrest-core-1; do CP=$CP:$(find $G -name "$j*.jar" ! -name "*sources*" ! -name "*javadoc*" ! -name "*common*" | sort | tail -1 | tr -d "\n"); done
J=$(ls -d $HOME/jdk/*/Contents/Home | tail -1)/bin/java; export CHUA_SEM_QUADRA=${CHUA_SEM_QUADRA-1} CHUA_AUTO=${CHUA_CLIPES:?pasta com os clipes}
one(){ CHUA_SO=$1 nice -n 5 $J -Xmx600m -cp $CP org.junit.runner.JUnitCore app.chua.core.AutoTest > $CHUA_CLIPES/$1$CHUA_NOTA.log 2>&1; grep -hE "@@ (NOTA|30|FALTA)|Exception" $CHUA_CLIPES/$1$CHUA_NOTA.log; }
n=0; for c in $(cut -d' ' -f1 $CHUA_CLIPES/auto.txt | grep "^$1"); do one $c & n=$((n+1)); [ $((n % ${CHUA_JUNTOS:-3})) = 0 ] && wait; done; wait
