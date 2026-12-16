#!/bin/zsh
# prep.sh pasta nome video.mp4 [inicio] [duracao]: quadros 640 px + caixas do modelo, para o AutoTest.
S=${0:A:h}; V=/private/tmp/claude-502/s/276782414556/scratchpad/venv/bin/python
nice -n 5 $V -I $S/det.py $S/../app/src/main/assets/visao.onnx "$3" "$1/$2" 3 $4 $5
