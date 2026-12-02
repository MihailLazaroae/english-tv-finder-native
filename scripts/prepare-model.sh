#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/main/assets
curl --fail --location --proto '=https' --tlsv1.2 --retry 2 -o app/src/main/assets/model.zip.tmp https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip
unzip -tq app/src/main/assets/model.zip.tmp
mv app/src/main/assets/model.zip.tmp app/src/main/assets/model.zip
