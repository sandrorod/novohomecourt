#!/bin/zsh
# render.sh script.py saida_prefixo: roda um script do boneco no Blender isolado
S=/private/tmp/claude-502/s/276782414556/scratchpad
BLENDER_USER_RESOURCES=$S/blend/user nice $S/blend/Blender.app/Contents/MacOS/Blender -b --python "$1" -- $S/mocap "$2" 2>&1 | grep -E "QUADROS|PRONTO|Error|Traceback|File \"|line [0-9]" | head -20
