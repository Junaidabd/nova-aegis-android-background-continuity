#!/usr/bin/env python3
"""Fast static validation for the NOVA Aegis source bundle."""
import pathlib, re, subprocess, sys, xml.etree.ElementTree as ET
ROOT = pathlib.Path(__file__).resolve().parents[1]
html = (ROOT / "app/src/main/assets/index.html").read_text(encoding="utf-8")
scripts = re.findall(r"<script>(.*?)</script>", html, re.S)
if len(scripts) != 1:
    raise SystemExit("Expected exactly one inline application script.")
tmp = ROOT / ".nova_validate_tmp.js"
try:
    tmp.write_text(scripts[0], encoding="utf-8")
    result = subprocess.run(["node", "--check", str(tmp)], capture_output=True, text=True)
    if result.returncode:
        raise SystemExit(result.stderr)
finally:
    tmp.unlink(missing_ok=True)
for xml_file in [ROOT / "app/src/main/AndroidManifest.xml", *ROOT.glob("app/src/main/res/**/*.xml")]:
    ET.parse(xml_file)
print("NOVA source validation passed: JavaScript syntax and Android XML.")
