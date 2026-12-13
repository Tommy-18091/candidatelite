#!/usr/bin/env bash
# Builds the zip to hand out: the deployed Tomcat (ROOT.war, bin/tomcat.sh, scripts/) plus the
# run guide and the data-model PDF, WITHOUT conf/candidatelite.properties (your database password), your own
# conf/ssl (your HTTPS private key), logs, work and temp contents, the exploded webapps/ROOT and Tomcat's
# sample apps. Instead of your conf/ssl it bundles a new self-signed localhost certificate made only for
# the zip (valid 825 days), so the machine that runs it needs no openssl. Run scripts/deploy.sh first.
#   scripts/package-tomcat.sh            -> ../candidatelite-tomcat.zip
set -euo pipefail
source "$(dirname "$0")/../deployment/env.sh"
OUT="${1:-$BUNDLE_ROOT/candidatelite-tomcat.zip}"
GUIDE="$DEV_ROOT/documentation/CandidateLite-Run-Guide.pdf"
DATA_MODEL="$DEV_ROOT/documentation/CandidateLite-Data-Model.pdf"
[ -f "$CATALINA_BASE/webapps/ROOT.war" ] || { echo "No webapps/ROOT.war. Run scripts/deploy.sh first." >&2; exit 1; }

# A fresh certificate for the zip, never your own key (needs openssl here, not on the target machine)
BUNDLED_SSL="$(mktemp -d)"; trap 'rm -rf "$BUNDLED_SSL"' EXIT
CERT_DIR="$BUNDLED_SSL" CERT_DAYS=825 bash "$CATALINA_BASE/scripts/create-certificate.sh" --force

python3 - "$CATALINA_BASE" "$OUT" "$BUNDLED_SSL" "$GUIDE" "$DATA_MODEL" <<'PY'
import os, sys, zipfile
base, out, ssl, *docs = sys.argv[1:]
top = os.path.basename(base.rstrip("/"))
skip_files = {"conf/candidatelite.properties", "temp/catalina.pid"}
skip_dirs_extra = ("conf/ssl",)                    # your HTTPS private key: the zip gets its own (below)
empty_dirs = ("logs", "temp", "work")              # kept, but without their contents
skip_dirs = ("webapps/ROOT", "webapps.dist", "automated_testcase/reports", "automated_testcase/report")
if os.path.exists(out):
    os.remove(out)
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for d in empty_dirs:
        info = zipfile.ZipInfo(f"{top}/{d}/")
        info.external_attr = (0o40755 << 16) | 0x10   # a directory, rwxr-xr-x (else unzip makes it unwritable)
        z.writestr(info, "")
    for root, dirs, files in os.walk(base):
        rel_root = os.path.relpath(root, base)
        rel_root = "" if rel_root == "." else rel_root + "/"
        dirs[:] = [d for d in dirs if (rel_root + d) not in skip_dirs + empty_dirs + skip_dirs_extra
                   and d != "__pycache__"]
        for f in files:
            rel = rel_root + f
            if rel not in skip_files:
                z.write(os.path.join(root, f), f"{top}/{rel}")  # keeps the executable bits
    info = zipfile.ZipInfo(f"{top}/conf/ssl/")
    info.external_attr = (0o40700 << 16) | 0x10       # rwx------ like create-certificate.sh
    z.writestr(info, "")
    for f in ("candidatelite.crt", "candidatelite.key"):
        z.write(os.path.join(ssl, f), f"{top}/conf/ssl/{f}")   # key keeps mode 600
    for doc in docs:
        if os.path.exists(doc):
            z.write(doc, f"{top}/{os.path.basename(doc)}")
        else:
            print(f"Warning: {doc} not found, left out of the zip", file=sys.stderr)
print(f"Wrote {out} ({os.path.getsize(out) // 1024 // 1024} MB)")
PY
