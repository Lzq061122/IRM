#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
IRM-004 测试语料生成器（仅用 Python 标准库）。

职责：
  1. 生成 test-fixtures/epub/ 下的全部 EPUB 样本（合法 EPUB3 / EPUB2 /
     fixed-layout / 复杂 inline markup / 5 个损坏样本）。
  2. 计算 test-fixtures/MANIFEST.json：列出每个 fixture 的相对路径、SHA-256、
     category（决定测试如何校验）、expected（预期行为）、description（内容描述）。

硬性约束（来自规格 IRM-004）：
  - EPUB 的 mimetype 必须是压缩包内的「第一个文件」且「不压缩」（ZIP_STORED）。
  - 所有正文均为自制原创英文，严禁复制任何受版权保护的内容。

用法：
  python make_fixtures.py
（默认以本脚本所在目录的上级作为 test-fixtures 根目录。）
"""

import hashlib
import json
import os
import zipfile

# ----------------------------------------------------------------------------
# 通用 XML 模板（全部为自制原创内容，主题互不相关以避免任何版权争议）
# ----------------------------------------------------------------------------

MIMETYPE = "application/epub+zip"


def _wrap_epub3_chapter(title, body_inner):
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<!DOCTYPE html>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" '
        'xmlns:epub="http://www.idpf.org/2007/ops" lang="en" '
        'xml:lang="en">\n'
        '<head><meta charset="utf-8"/><title>' + title + '</title></head>\n'
        '<body>\n' + body_inner + '\n</body>\n</html>\n'
    )


def _wrap_epub2_chapter(title, body_inner):
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" '
        '"http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en">\n'
        '<head><title>' + title + '</title></head>\n'
        '<body>\n' + body_inner + '\n</body>\n</html>\n'
    )


def _container_xml(opf_path):
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<container version="1.0" '
        'xmlns="urn:oasis:names:tc:opendocument:xmlns:container">\n'
        '  <rootfiles>\n'
        '    <rootfile full-path="' + opf_path + '" '
        'media-type="application/oebps-package+xml"/>\n'
        '  </rootfiles>\n'
        '</container>\n'
    )


def _opf_epub3(uid, title, manifest_items, spine_itemrefs,
               extra_meta=""):
    items = "\n".join(
        '    <item id="%s" href="%s" media-type="%s"%s/>'
        % (i["id"], i["href"], i["media"], i.get("props", ""))
        for i in manifest_items
    )
    refs = "\n".join(
        '    <itemref idref="%s"/>' % r for r in spine_itemrefs
    )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0" '
        'unique-identifier="bookid" xml:lang="en">\n'
        '  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">\n'
        '    <dc:identifier id="bookid">' + uid + '</dc:identifier>\n'
        '    <dc:title>' + title + '</dc:title>\n'
        '    <dc:language>en</dc:language>\n'
        '    <dc:creator>IRM Test Corpus</dc:creator>\n'
        '    <meta property="dcterms:modified">2026-01-01T00:00:00Z</meta>\n'
        + extra_meta +
        '  </metadata>\n'
        '  <manifest>\n' + items + '\n  </manifest>\n'
        '  <spine>\n' + refs + '\n  </spine>\n'
        '</package>\n'
    )


def _opf_epub2(uid, title, manifest_items, spine_itemrefs, ncx_href):
    items = "\n".join(
        '    <item id="%s" href="%s" media-type="%s"/>'
        % (i["id"], i["href"], i["media"])
        for i in manifest_items
    )
    refs = "\n".join(
        '    <itemref idref="%s"/>' % r for r in spine_itemrefs
    )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="2.0" '
        'unique-identifier="bookid">\n'
        '  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" '
        'xmlns:opf="http://www.idpf.org/2007/opf">\n'
        '    <dc:identifier id="bookid" opf:scheme="UUID">' + uid + '</dc:identifier>\n'
        '    <dc:title>' + title + '</dc:title>\n'
        '    <dc:language>en</dc:language>\n'
        '    <dc:creator>IRM Test Corpus</dc:creator>\n'
        '  </metadata>\n'
        '  <manifest>\n' + items + '\n  </manifest>\n'
        '  <spine toc="ncx">\n' + refs + '\n  </spine>\n'
        '</package>\n'
    )


def _ncx_epub2(uid, title, nav_points):
    points = "\n".join(
        '    <navPoint id="%s" playOrder="%d">\n'
        '      <navLabel><text>%s</text></navLabel>\n'
        '      <content src="%s"/>\n'
        '    </navPoint>'
        % (p["id"], p["order"], p["text"], p["src"])
        for p in nav_points
    )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">\n'
        '  <head><meta name="dtb:uid" content="' + uid + '"/></head>\n'
        '  <docTitle><text>' + title + '</text></docTitle>\n'
        '  <navMap>\n' + points + '\n  </navMap>\n'
        '</ncx>\n'
    )


# ----------------------------------------------------------------------------
# 各 fixture 的内容构建（返回 {zip内相对路径: bytes}）
# ----------------------------------------------------------------------------

def epub3_reflowable():
    """合法 EPUB3 重排样本：原创短篇《Driftwood Point 的灯塔》。"""
    chap1 = _wrap_epub3_chapter(
        "The Lighthouse on Driftwood Point",
        "<h1>The Lighthouse on Driftwood Point</h1>\n"
        "<p>The keeper climbed the narrow stair before the sun. "
        "A cold wind carried salt across the rocks, and the lamp "
        "above him turned slow circles in the dark.</p>\n"
        "<p>He noted each passing ship in a thick book. "
        "Some nights were quiet; some brought storms that shook "
        "the glass and left the shore in foam.</p>",
    )
    chap2 = _wrap_epub3_chapter(
        "A Visitor",
        "<h1>A Visitor</h1>\n"
        "<p>A small boat arrived at dawn with a letter and a child. "
        "The keeper read the words twice, then smiled at the quiet "
        "face by the door.</p>",
    )
    nav = _wrap_epub3_chapter(
        "Table of Contents",
        "<nav epub:type=\"toc\" xmlns:epub=\"http://www.idpf.org/2007/ops\">\n"
        "  <ol>\n"
        "    <li><a href=\"chapter1.xhtml\">The Lighthouse</a></li>\n"
        "    <li><a href=\"chapter2.xhtml\">A Visitor</a></li>\n"
        "  </ol>\n"
        "</nav>",
    )
    opf = _opf_epub3(
        "urn:uuid:11111111-1111-1111-1111-111111111111",
        "The Lighthouse on Driftwood Point",
        [
            {"id": "nav", "href": "nav.xhtml",
             "media": "application/xhtml+xml", "props": " properties=\"nav\""},
            {"id": "chap1", "href": "chapter1.xhtml",
             "media": "application/xhtml+xml"},
            {"id": "chap2", "href": "chapter2.xhtml",
             "media": "application/xhtml+xml"},
        ],
        ["nav", "chap1", "chap2"],
    )
    return {
        "META-INF/container.xml": _container_xml("OEBPS/content.opf").encode("utf-8"),
        "OEBPS/content.opf": opf.encode("utf-8"),
        "OEBPS/nav.xhtml": nav.encode("utf-8"),
        "OEBPS/chapter1.xhtml": chap1.encode("utf-8"),
        "OEBPS/chapter2.xhtml": chap2.encode("utf-8"),
    }


def epub2_reflowable():
    """合法 EPUB2 样本：原创田野笔记《常见鸟类札记》。"""
    chap1 = _wrap_epub2_chapter(
        "Notes on Common Birds",
        "<h1>Notes on Common Birds</h1>\n"
        "<p>The robin returns when the frost leaves the ground. "
        "It builds a cup of mud and hair beneath the eaves.</p>\n"
        "<p>The heron stands still for an hour, then strikes "
        "with a single quick motion at the shallow water.</p>",
    )
    ncx = _ncx_epub2(
        "urn:uuid:22222222-2222-2222-2222-222222222222",
        "Notes on Common Birds",
        [{"id": "np1", "order": 1, "text": "Common Birds",
          "src": "chapter1.xhtml"}],
    )
    opf = _opf_epub2(
        "urn:uuid:22222222-2222-2222-2222-222222222222",
        "Notes on Common Birds",
        [
            {"id": "ncx", "href": "toc.ncx",
             "media": "application/x-dtbncx+xml"},
            {"id": "chap1", "href": "chapter1.xhtml",
             "media": "application/xhtml+xml"},
        ],
        ["chap1"],
        "toc.ncx",
    )
    return {
        "META-INF/container.xml": _container_xml("OEBPS/content.opf").encode("utf-8"),
        "OEBPS/content.opf": opf.encode("utf-8"),
        "OEBPS/toc.ncx": ncx.encode("utf-8"),
        "OEBPS/chapter1.xhtml": chap1.encode("utf-8"),
    }


def fixed_layout():
    """fixed-layout 样本（EPUB3 + rendition:layout=pre-paginated）。

    IRM 阅读器应「拒绝」此类固定布局书：本 fixture 用于断言该标记存在，
    若某次回归把预分页标记去掉，测试会失败。
    """
    page = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<!DOCTYPE html>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" lang="en" '
        'xml:lang="en">\n'
        '<head><meta charset="utf-8"/><title>Solar System Poster</title>'
        '<style>body{margin:0}</style></head>\n'
        '<body style="width:600px;height:800px">\n'
        '<svg xmlns="http://www.w3.org/2000/svg" width="600" height="800" '
        'viewBox="0 0 600 800">\n'
        '  <rect width="600" height="800" fill="#0b1026"/>\n'
        '  <circle cx="300" cy="400" r="60" fill="#ffd24a"/>\n'
        '  <text x="300" y="500" fill="#fff" font-size="28" '
        'text-anchor="middle">The Solar System</text>\n'
        '</svg>\n'
        '</body>\n</html>\n'
    )
    opf = _opf_epub3(
        "urn:uuid:33333333-3333-3333-3333-333333333333",
        "Solar System Poster",
        [
            {"id": "page1", "href": "page1.xhtml",
             "media": "application/xhtml+xml", "props": " properties=\"svg\""},
        ],
        ["page1"],
        extra_meta=(
            '    <meta property="rendition:layout">pre-paginated</meta>\n'
            '    <meta property="rendition:orientation">portrait</meta>\n'
            '    <meta property="rendition:spread">none</meta>\n'
        ),
    )
    return {
        "META-INF/container.xml": _container_xml("OEBPS/content.opf").encode("utf-8"),
        "OEBPS/content.opf": opf.encode("utf-8"),
        "OEBPS/page1.xhtml": page.encode("utf-8"),
    }


def complex_markup():
    """复杂 inline markup：嵌套 span/em/strong、脚注、跨段落锚点。"""
    chap = _wrap_epub3_chapter(
        "Marginalia",
        "<h1>Marginalia</h1>\n"
        "<p>The <em>quick</em> fox <strong>jumped</strong> over the\n"
        "  <span class=\"phrase\">lazy <em>dog</em> asleep</span> by the wall.</p>\n"
        "<p>She whispered a <span epub:type=\"footnote\">quiet note"
        "<span id=\"fn1\"/></span> no one heard.</p>\n"
        "<aside epub:type=\"footnote\">Footnote: the note points back to\n"
        "  <a href=\"chapter1.xhtml#fn1\">the marked word</a> in the text.</aside>\n",
    )
    opf = _opf_epub3(
        "urn:uuid:44444444-4444-4444-4444-444444444444",
        "Marginalia",
        [
            {"id": "chap1", "href": "chapter1.xhtml",
             "media": "application/xhtml+xml"},
        ],
        ["chap1"],
    )
    return {
        "META-INF/container.xml": _container_xml("OEBPS/content.opf").encode("utf-8"),
        "OEBPS/content.opf": opf.encode("utf-8"),
        "OEBPS/chapter1.xhtml": chap.encode("utf-8"),
    }


# ----------------------------------------------------------------------------
# 损坏样本
# ----------------------------------------------------------------------------

def corrupt_mimetype_wrong():
    """mimetype 内容错误（非 application/epub+zip）。"""
    files = epub3_reflowable()
    # 覆盖 mimetype 内容即可，结构保持有效
    files["mimetype"] = b"application/x-not-an-epub"
    return files


def corrupt_mimetype_not_first():
    """mimetype 存在且内容正确，但不是压缩包内第一个文件。"""
    files = epub3_reflowable()
    # 先写一个其它条目，mimetype 保留但故意不在首位
    files = {"README.txt": b"this file must not be first\n"} | files
    files["mimetype"] = MIMETYPE.encode("utf-8")
    return files


def corrupt_missing_container():
    """缺少 META-INF/container.xml。"""
    files = epub3_reflowable()
    del files["META-INF/container.xml"]
    return files


def corrupt_opf_broken():
    """OPF 不是合法 XML（标签未闭合）。"""
    files = epub3_reflowable()
    broken = (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0">\n'
        '  <metadata><dc:identifier>urn:uuid:bad</dc:identifier>\n'
        '  <!-- 下面这行标签未闭合，XML 解析应失败 -->\n'
        '  <manifest>\n'
    )
    files["OEBPS/content.opf"] = broken.encode("utf-8")
    return files


def corrupt_spine_missing():
    """spine 指向一个 manifest 项中 href 不存在的资源。"""
    chap_missing = _wrap_epub3_chapter(
        "Missing", "<p>This file is intentionally absent from the zip.</p>"
    )
    files = epub3_reflowable()
    opf = _opf_epub3(
        "urn:uuid:55555555-5555-5555-5555-555555555555",
        "Broken Spine",
        [
            {"id": "chap1", "href": "chapter1.xhtml",
             "media": "application/xhtml+xml"},
            # chap2 声明了，但对应文件不写入 zip
            {"id": "chap2", "href": "chapter2.xhtml",
             "media": "application/xhtml+xml"},
        ],
        ["chap1", "chap2"],
    )
    files["OEBPS/content.opf"] = opf.encode("utf-8")
    # 制造 spine 悬空：manifest 声明 chapter2.xhtml，但对应文件不写入 zip
    files.pop("OEBPS/chapter2.xhtml", None)
    return files


# ----------------------------------------------------------------------------
# 写入 EPUB（mimetype 必须首个且 ZIP_STORED）
# ----------------------------------------------------------------------------

def write_epub(out_path, files, mimetype_first=True):
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    if mimetype_first:
        # 合法/默认情况：注入标准 mimetype 作为首个条目（不压缩）。
        # 若调用方自带 mimetype（损坏样本覆盖），以它为准。
        payload = dict(files)
        payload["mimetype"] = files.get("mimetype", MIMETYPE.encode("utf-8"))
        ordered = ["mimetype"] + [k for k in files if k != "mimetype"]
    else:
        # 调用方控制顺序（如 corrupt-mimetype-not-first），mimetype 已在 files 中。
        payload = dict(files)
        ordered = list(files.keys())
    with zipfile.ZipFile(out_path, "w") as z:
        for name in ordered:
            data = payload[name]
            if name == "mimetype":
                # 硬约束：mimetype 必须不压缩
                z.writestr(name, data, compress_type=zipfile.ZIP_STORED)
            else:
                z.writestr(name, data, compress_type=zipfile.ZIP_DEFLATED)


# ----------------------------------------------------------------------------
# MANIFEST 构建
# ----------------------------------------------------------------------------

def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.dirname(here)  # test-fixtures/
    epub_dir = os.path.join(root, "epub")
    os.makedirs(epub_dir, exist_ok=True)

    # (输出文件名, 文件字典, category, expected, description, mimetype_first)
    fixtures = [
        ("epub3-reflowable.epub", epub3_reflowable(), "epub3",
         {"status": "ready"},
         "合法 EPUB3 重排样本，2 章原创短篇，含 nav 文档。", True),
        ("epub2-reflowable.epub", epub2_reflowable(), "epub2",
         {"status": "ready"},
         "合法 EPUB2 样本，1 章原创田野笔记，含 NCX。", True),
        ("fixed-layout.epub", fixed_layout(), "fixed-layout",
         {"status": "rejected",
          "reason": "rendition:layout=pre-paginated，IRM 仅支持重排书"},
         "fixed-layout 海报样本，应被 IRM 拒绝（断言预分页标记存在）。", True),
        ("complex-markup.epub", complex_markup(), "epub3",
         {"status": "ready"},
         "合法 EPUB3，覆盖嵌套 span/em/strong、脚注与跨段落锚点。", True),
        ("corrupt-mimetype-wrong.epub", corrupt_mimetype_wrong(),
         "corrupt-mimetype-wrong",
         {"status": "rejected", "reason": "mimetype 内容非 application/epub+zip"},
         "mimetype 内容错误，应被拒绝。", True),
        ("corrupt-mimetype-not-first.epub", corrupt_mimetype_not_first(),
         "corrupt-mimetype-not-first",
         {"status": "rejected", "reason": "mimetype 非压缩包首个文件"},
         "mimetype 存在但非首个条目，应被拒绝。", False),
        ("corrupt-missing-container.epub", corrupt_missing_container(),
         "corrupt-missing-container",
         {"status": "rejected", "reason": "缺少 META-INF/container.xml"},
         "缺少 container.xml，应被拒绝。", True),
        ("corrupt-opf-broken.epub", corrupt_opf_broken(),
         "corrupt-opf-broken",
         {"status": "rejected", "reason": "OPF 不是合法 XML"},
         "OPF 标签未闭合，解析应失败。", True),
        ("corrupt-spine-missing.epub", corrupt_spine_missing(),
         "corrupt-spine-missing",
         {"status": "rejected", "reason": "spine 指向不存在的资源"},
         "spine 引用的 chapter2.xhtml 未出现在 zip 中。", True),
    ]

    manifest = {
        "generatedBy": "tools/make_fixtures.py",
        "note": "每个 fixture 的相对路径、SHA-256、category 与预期行为。"
                "测试读取本文件做完整性/hash 校验。",
        "fixtures": [],
    }

    for fname, files, category, expected, desc, mtf in fixtures:
        out = os.path.join(epub_dir, fname)
        write_epub(out, files, mimetype_first=mtf)
        manifest["fixtures"].append({
            "path": "epub/" + fname,
            "category": category,
            "expected": expected,
            "description": desc,
            "sha256": sha256_of(out),
        })

    manifest_path = os.path.join(root, "MANIFEST.json")
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print("Wrote", len(manifest["fixtures"]), "EPUB fixtures + MANIFEST.json")


if __name__ == "__main__":
    main()
