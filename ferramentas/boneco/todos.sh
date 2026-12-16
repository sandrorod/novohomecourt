#!/bin/zsh
# todos.sh pasta: renderiza todos os movimentos usados no app (lista abaixo: nome clipe início fim bola)
D=${0:A:h}; O=$1
while read nome clip a b bola; do
  [ -z "$nome" ] && continue; mkdir -p $O/$nome
  CHUA_CLIP=$clip,$a,$b,$bola zsh $D/render.sh $D/anima.py $O/$nome | sed "s/^/$nome /"
done <<'L'
drible 06_05 0 2 drible
crossover 06_06 0 2.4 drible
arremesso 124_05 3.0 5.0 arremesso
salto 13_40 0.9 2.4 nada
defesa 102_26 0.6 2.6 nada
alcance 13_30 0.2 2.6 nada
avanco 102_27 0.5 1.25 nada
L
echo FIM
