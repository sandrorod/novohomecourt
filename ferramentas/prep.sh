#!/bin/zsh
# prep.sh pasta nome video.mp4: quadros 640 px, caixas do modelo e a linha em auto.txt, para o AutoTest. PY = python com numpy e onnxruntime.
F=~/.ffmpeg-static/node_modules/ffmpeg-static/ffmpeg; P=${0:A:h}
$F -v error -y -i "$3" -vf "fps=30,scale=w=640:h=640:force_original_aspect_ratio=decrease:force_divisible_by=2" -pix_fmt yuv444p -f rawvideo "$1/$2.yuv" </dev/null
t=($($F -hide_banner -i "$3" -vf "scale=w=640:h=640:force_original_aspect_ratio=decrease:force_divisible_by=2" -frames:v 1 -f null - </dev/null 2>&1 | grep -oE ", [0-9]{2,4}x[0-9]{2,4}" | tail -1 | grep -oE "[0-9]+"))
nice -n 5 ${PY:?} -I $P/det2.py $P/../app/src/main/assets/visao.onnx "$1" "$2" $t[1] $t[2]
echo "$2.yuv $t[1] $t[2] ?" >> "$1/auto.txt"
