#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
found=$(git ls-files '*.kt' '*.kts' '*.ts' '*.tsx' '*.css' '*.html' | xargs grep -nE '(^|[[:space:];{])//|^[[:space:]]*/\*|[[:space:]]\*/|<!--' || true)
if [ -n "$found" ]; then
  printf 'Comments are not allowed in code:\n%s\n' "$found"
  exit 1
fi
