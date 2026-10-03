"""Package the hand-written Reader QA EPUB and check oracle transcription."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile
import json
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent
ORACLE = json.loads((ROOT / "oracle.json").read_text(encoding="utf-8"))
tree = ET.parse(ROOT / "chapter.xhtml")
ns = {"x": "http://www.w3.org/1999/xhtml"}
blocks = {p.attrib["id"]: "".join(p.itertext()) for p in tree.findall(".//x:p", ns)}
assert blocks == {b["id"]: b["text"] for b in ORACLE["blocks"]}
for target in ORACLE["targets"]:
    assert blocks[target["block"]][target["start"]:target["end"]] == target["surface"], target["id"]
for absent in ORACLE["absentTokens"]:
    assert all(absent not in block for block in blocks.values()), absent

output = ROOT / "reader-word-interaction.epub"
with ZipFile(output, "w") as epub:
    mime = (ROOT / "mimetype").read_bytes()
    assert mime == b"application/epub+zip"
    epub.writestr("mimetype", mime, compress_type=ZIP_STORED)
    epub.write(ROOT / "container.xml", "META-INF/container.xml", compress_type=ZIP_DEFLATED)
    for name in ("content.opf", "nav.xhtml", "chapter.xhtml"):
        epub.write(ROOT / name, f"OEBPS/{name}", compress_type=ZIP_DEFLATED)
print(f"{output.name} sha256={sha256(output.read_bytes()).hexdigest()}")
