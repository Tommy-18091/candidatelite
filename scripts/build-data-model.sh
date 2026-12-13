#!/usr/bin/env bash
# Regenerates documentation/data-model/data-model.html and prints it to
# documentation/CandidateLite-Data-Model.pdf with headless Chrome/Chromium.
set -euo pipefail
DEV_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CHROME="${CHROME:-$(command -v google-chrome || command -v chromium || command -v chromium-browser || true)}"
[ -n "$CHROME" ] || { echo "Chrome or Chromium not found; set CHROME=/path/to/chrome" >&2; exit 1; }
python3 "$DEV_ROOT/documentation/data-model/build_data_model.py"
"$CHROME" --headless --disable-gpu --no-pdf-header-footer \
  --print-to-pdf="$DEV_ROOT/documentation/CandidateLite-Data-Model.pdf" \
  "file://$DEV_ROOT/documentation/data-model/data-model.html" 2>/dev/null
echo "Wrote documentation/CandidateLite-Data-Model.pdf"
