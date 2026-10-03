"""Package the QA authored apostrophe and navigation corpus."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile
import json
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
ORACLE = json.loads((ROOT / "oracle.json").read_text(encoding="utf-8"))

for chapter in ORACLE["chapters"]:
    tree = ET.parse(ROOT / chapter["file"])
    ns = {"x": "http://www.w3.org/1999/xhtml"}
    blocks = {p.attrib["id"]: "".join(p.itertext()) for p in tree.findall(".//x:p", ns)}
    for target in chapter.get("targets", []):
        actual = blocks[target["block"]][target["start"]:target["end"]]
        assert actual == target["surface"], (target["id"], actual)

output = ROOT / "qa-arbitration.epub"
with ZipFile(output, "w") as epub:
    epub.writestr("mimetype", b"application/epub+zip", compress_type=ZIP_STORED)
    epub.write(ROOT / "container.xml", "META-INF/container.xml", compress_type=ZIP_DEFLATED)
    for name in ("content.opf", "nav.xhtml", "apostrophes.xhtml", "long.xhtml", "end.xhtml"):
        epub.write(ROOT / name, f"OEBPS/{name}", compress_type=ZIP_DEFLATED)
print(f"{output.name} sha256={sha256(output.read_bytes()).hexdigest()}")
