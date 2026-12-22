#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - <<'PY'
from pathlib import Path
import re, xml.etree.ElementTree as ET
code=Path("app/src/main/java/com/olgunteknoloji/netgoruntu/MainActivity.java").read_text()
startup=re.search(r'void onCreate\(Bundle saved\)\{([^}]*)\}',code).group(1)
assert startup.endswith("build();controls();initializeSessionStorage();"), startup
clean=re.search(r'void initializeSessionStorage\(\)\{([^}]*)\}',code).group(1)
assert 'cleanupOrphans(id)' in clean and 'AlertDialog' not in clean and 'resumeSaved' not in clean
assert 'offerSession(' not in code and 'setTitle("Önceki inceleme")' not in code
assert 'if(!loaded){showSavedSessionMenu(id);return;}' in code
assert 'if(w==0)resumeSaved(id);else confirmDeleteSession(id);' in code
a='{http://schemas.android.com/apk/res/android}'
icon=ET.parse("app/src/main/res/drawable/ic_app.xml").getroot()
assert icon.tag=='vector'
assert any(p.get(a+'name')=='Netlik' and p.get(a+'pathData') for p in icon.findall('path'))
print("PASS no automatic previous-session prompt; explicit recovery retained; Netlik icon")
PY
