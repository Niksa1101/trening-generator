#!/usr/bin/env bash
# Generise tonove tajmera (cisti sinusi, bez licenci) u src/main/res/raw. Potreban je ffmpeg sa libvorbis.
# Pokretanje iz android/app: bash tools/generate-beeps.sh
set -euo pipefail
OUT="$(dirname "$0")/../src/main/res/raw"
mkdir -p "$OUT"
ENC=(-ac 1 -ar 44100 -c:a libvorbis -q:a 4)

# beep_short: 1000 Hz, 150 ms (3-2-1 upozorenje)
ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=1000:duration=0.15:sample_rate=44100" \
  -af "afade=t=in:d=0.005,afade=t=out:st=0.145:d=0.005,volume=0.8" "${ENC[@]}" "$OUT/beep_short.ogg"

# beep_long: 700 Hz, 500 ms (pocetak intervala / nivoa)
ffmpeg -y -loglevel error -f lavfi -i "sine=frequency=700:duration=0.5:sample_rate=44100" \
  -af "afade=t=in:d=0.005,afade=t=out:st=0.49:d=0.01,volume=0.8" "${ENC[@]}" "$OUT/beep_long.ogg"

# beep_triple: tri impulsa od 100 ms na 1000 Hz (kraj pauze, EMOM-a, testa)
ffmpeg -y -loglevel error -f lavfi \
  -i "aevalsrc=0.8*sin(2*PI*1000*t)*lt(mod(t\,0.2)\,0.1)*min(1\,min(mod(t\,0.2)/0.005\,(0.1-mod(t\,0.2))/0.005)):d=0.5:s=44100" \
  "${ENC[@]}" "$OUT/beep_triple.ogg"
