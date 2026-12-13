#!/usr/bin/env bash
# Renders documentation/tech-stack/tech-stack.html to documentation/CandidateLite-Tech-Stack.pdf
# with headless Chrome/Chromium (set CHROME=/path/to/chrome if it is not found).
set -euo pipefail
DEV_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CHROME="${CHROME:-$(command -v google-chrome || command -v chromium || command -v chromium-browser || true)}"
[ -n "$CHROME" ] || { echo "Chrome or Chromium not found; set CHROME=/path/to/chrome" >&2; exit 1; }
"$CHROME" --headless --disable-gpu --no-pdf-header-footer \
  --print-to-pdf="$DEV_ROOT/documentation/CandidateLite-Tech-Stack.pdf" \
  "file://$DEV_ROOT/documentation/tech-stack/tech-stack.html" 2>/dev/null
echo "Wrote documentation/CandidateLite-Tech-Stack.pdf"
