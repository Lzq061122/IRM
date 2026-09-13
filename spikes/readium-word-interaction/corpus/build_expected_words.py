#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build_expected_words.py — IRM-005 A1 真值表生成器 (corpus-agent)

两套语料，一个脚本，同一套 schema：
------------------------------------------------------------------
1) --corpus real      -> 真实语料（epub2-reflowable / epub3-reflowable / complex-markup）
                         输出 expected-words.json（N=64 基线）
2) --corpus synthetic -> 自制合成语料 high-risk.epub（专打高风险定位场景）
                         输出 synthetic/expected-words-synthetic.json

为什么需要合成语料
------------------
Readium 3.0.0 的 Decoration 定位是 JS 在 DOM 里拿 before/highlight/after 做**模糊文本
匹配**（bitap / 编辑距离）。风险最高的一类是「词被 inline 标签从中间切开」——DOM 里
该词的文本节点是碎的。真实语料里这类 case 有 0 个（见 real 语料的 crossesInlineTag
全 false），等于最容易翻车的地方没被覆盖。合成语料专门补这一块。

输出的 before/highlight/after **必须等于浏览器渲染后的 textContent**，否则 Readium 的
模糊匹配会偏，导致误判成 "Readium 不行"。

用法
----
    set PY=C:\\Users\\Administrator\\.workbuddy\\binaries\\python\\versions\\3.13.12\\python.exe
    set S=E:\\IRM\\spikes\\readium-word-interaction\\corpus\\build_expected_words.py

    %PY% %S%                                  # 默认 real
    %PY% %S% --corpus real      --self-check
    %PY% %S% --corpus synthetic --build-epub --self-check

可选参数：
    --corpus {real,synthetic}  选语料（默认 real）
    --out <path>               指定输出 JSON 路径
    --fixtures <dir>           真实 EPUB 目录（默认 E:\\IRM\\test-fixtures\\epub）
    --synthetic-dir <dir>      合成语料目录（默认脚本同目录/synthetic）
    --build-epub               (synthetic) 重新生成 high-risk.epub
    --self-check               生成后重跑一遍并比对两次输出字节是否完全一致（确定性校验）

无第三方依赖，仅用 Python 标准库。确定性：同一输入两次运行输出字节完全一致
（所有集合都显式排序，不依赖 hash 序 / 字典随机化；EPUB 的 zip 时间戳与压缩方式固定）。
"""

import argparse
import hashlib
import io
import json
import os
import re
import sys
import zipfile
import xml.etree.ElementTree as ET
from collections import Counter, OrderedDict

# --------------------------------------------------------------------------- #
# 常量（real 语料）
# --------------------------------------------------------------------------- #

DEFAULT_FIXTURES_DIR = r"E:\IRM\test-fixtures\epub"
DEFAULT_OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "expected-words.json")
DEFAULT_SYNTH_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "synthetic")

BOOKS = ["epub2-reflowable", "epub3-reflowable", "complex-markup"]

TARGET_WORDS_RAW = [
    "obstinate", "melancholy", "scrutinize", "ephemeral", "resilient",
    "ambiguous", "tedious", "vivid", "reluctant", "profound",
    "intricate", "luminous", "derelict", "candid", "mundane",
    "augment", "plausible", "ardent", "obscure", "trivial",
    "coherent", "stagnant", "eloquent", "plausible",
]
TARGET_WORDS = list(OrderedDict.fromkeys(w.lower() for w in TARGET_WORDS_RAW))

MAX_PER_WORD_PER_HREF = 6
MAX_PER_BOOK = 40
MAX_TOTAL = 120
CONTEXT_CHARS = 32
MIN_FALLBACK_LEN = 5

CONTAINER_NS = "urn:oasis:names:tc:opendocument:xmlns:container"
OPF_NS = "http://www.idpf.org/2007/opf"

BLOCK_TAGS = {
    "address", "article", "aside", "blockquote", "dd", "div", "dl", "dt",
    "figcaption", "figure", "footer", "h1", "h2", "h3", "h4", "h5", "h6",
    "header", "hr", "li", "main", "nav", "ol", "p", "pre", "section",
    "table", "td", "th", "tr", "ul",
}
DROP_TAGS = {"head", "script", "style", "title", "meta", "link", "base"}
BREAK_TAGS = {"br"}

TOKEN_RE = re.compile(r"[A-Za-z]+")
SENT_END_RE = re.compile(r"[.!?]+(?=\s|$)")

# --------------------------------------------------------------------------- #
# 常量（synthetic 语料）
# --------------------------------------------------------------------------- #

SYNTH_BOOK_ID = "high-risk"
SYNTH_EPUB_NAME = "high-risk.epub"
SYNTH_OUT_NAME = "expected-words-synthetic.json"

SYNTH_HREF_CH1 = "OEBPS/ch01-splits.xhtml"
SYNTH_HREF_CH2 = "OEBPS/ch02-boundaries.xhtml"

NBSP = "\u00a0"   # U+00A0 NO-BREAK SPACE
SHY = "\u00ad"    # U+00AD SOFT HYPHEN
RSQ = "\u2019"    # U+2019 RIGHT SINGLE QUOTATION MARK

# 合成语料的分词器：允许词内出现 连字符 / 直撇号 / 右单引号 / NBSP / 软连字符。
# 之所以把这些算作「词内连接符」而不是分隔符，是因为它们在本语料里都是被【故意】
# 塞进词中间的，目的就是逼 Readium 的模糊匹配处理它们。
SYNTH_TOKEN_RE = re.compile(r"[A-Za-z]+(?:[\-\'\u2019\u00a0\u00ad][A-Za-z]+)*")

# 风险类别 -> 派单表格行号。row 0 = 基线（真实语料），不是派单表格里的行。
RISK_CATEGORY_TABLE = OrderedDict([
    ("inlineTagSplit", OrderedDict([
        ("tableRow", 1),
        ("desc", "词被 inline 标签从中间切开，如 ob<em>st</em>inate；DOM 里文本节点是碎的"),
    ])),
    ("nbspInsideWord", OrderedDict([
        ("tableRow", 2),
        ("desc", "U+00A0 夹在词中间，surface/highlight 内含 NBSP"),
    ])),
    ("nbspAroundWord", OrderedDict([
        ("tableRow", 2),
        ("desc", "U+00A0 紧贴词的两侧，before/after 上下文含 NBSP"),
    ])),
    ("softHyphen", OrderedDict([
        ("tableRow", 3),
        ("desc", "U+00AD 软连字符在词中间；textContent 含 U+00AD 但视觉上不可见"),
    ])),
    ("apostrophe", OrderedDict([
        ("tableRow", 4),
        ("desc", "撇号变体：U+0027 直撇号 与 U+2019 右单引号"),
    ])),
    ("hyphenCompound", OrderedDict([
        ("tableRow", 5),
        ("desc", "ASCII 连字符复合词；本真值表把整个复合词算【一个】词"),
    ])),
    ("repeatInParagraph", OrderedDict([
        ("tableRow", 6),
        ("desc", "同一 surface 在同一段落内出现 3 次，验证 ordinal 定位是否稳"),
    ])),
    ("crossBlockFalseMatch", OrderedDict([
        ("tableRow", 7),
        ("desc", "目标词由前一段尾 + 后一段首拼成，before/after 故意越界；expectedToFail=true"),
    ])),
    ("baseline", OrderedDict([
        ("tableRow", 0),
        ("desc", "真实语料基线：crossesInlineTag 全为 false 的简单词"),
    ])),
])

MIN_PER_CATEGORY = 3

FIELD_DEFINITIONS = OrderedDict([
    ("id", "条目编号。real 语料为 w001..wNNN，synthetic 语料为 s001..sNNN（前缀不同，便于两表合并时不撞 key）。"),
    ("bookId", "语料书标识。real: epub2-reflowable / epub3-reflowable / complex-markup；synthetic: high-risk。"),
    ("href", "该词所在的 spine 文档在 EPUB 内的完整路径（相对 EPUB 根）。"),
    ("ordinalInHref",
     "【定义写死】该条目在 (bookId, href) 内、按【文档顺序】的 0-based 序号。"
     "即『本真值表在该文档里列出的第几条』，而【不是】『该 surface 在本文档里第几次出现』。"
     "例：某文档列了 5 条，ordinalInHref 就是 0,1,2,3,4；即使其中 3 条 surface 相同，序号也不重复、不跳号。"),
    ("surface", "目标词的渲染后文本切片。对合成语料，这是 DOM textContent 的【原样】切片，可能包含 U+00A0 / U+00AD / 撇号 / 连字符，未做视觉规范化。"),
    ("before", f"紧邻 highlight 之前的上下文，最多 {CONTEXT_CHARS} 个字符，在同一块级元素内裁剪。"),
    ("highlight", "要被定位/装饰的目标词本身。恒等于 surface。Readium 用它做模糊文本匹配。"),
    ("after", f"紧邻 highlight 之后的上下文，最多 {CONTEXT_CHARS} 个字符，在同一块级元素内裁剪。"),
    ("sentence", "该词所在的渲染后句子。对 crossBlockFalseMatch 类别，这是『跨块拼接出来的假句子』= before+highlight+after，真实 DOM 里并不存在。"),
    ("crossesInlineTag", "目标词的字符是否落在不同的源元素/文本节点里（true = 被 inline 标签切开）。"),
    ("riskCategory", "风险类别，取值见 meta.riskCategorySummary。real 语料恒为 baseline。"),
    ("expectedToFail",
     "true = 本条目【预期定位失败】。只有 crossBlockFalseMatch 类别为 true：这类词的 before/after 故意跨块级边界，"
     "Readium 若『定位成功』反而是误匹配（应记为缺陷）。验收矩阵对这类条目应把判据取反。"),
])


# --------------------------------------------------------------------------- #
# 小工具
# --------------------------------------------------------------------------- #

def local_name(tag):
    """ElementTree 的 tag 可能带 {ns}；返回小写 local name。非元素节点返回 ''。"""
    if not isinstance(tag, str):
        return ""
    return tag.rsplit("}", 1)[-1].lower()


def collapse_ws(text, owners):
    """
    浏览器式空白折叠：把连续 ASCII 空白折叠为单个空格，并去掉首尾空格。
    NBSP(U+00A0) 与 soft hyphen(U+00AD) 浏览器不折叠，这里原样保留。
    返回 (折叠后文本, 折叠后每个字符 -> 原 owners 索引 的映射)
    """
    out_chars = []
    out_owner_idx = []
    prev_ws = False
    n = len(text)
    for i in range(n):
        ch = text[i]
        if ch in " \t\r\n\f\v":
            if not prev_ws:
                out_chars.append(" ")
                out_owner_idx.append(i)
            prev_ws = True
        else:
            out_chars.append(ch)
            out_owner_idx.append(i)
            prev_ws = False
    start = 0
    while start < len(out_chars) and out_chars[start] == " ":
        start += 1
    end = len(out_chars)
    while end > start and out_chars[end - 1] == " ":
        end -= 1
    return "".join(out_chars[start:end]), out_owner_idx[start:end]


def sha256_hex(data):
    return hashlib.sha256(data).hexdigest()


# --------------------------------------------------------------------------- #
# EPUB 解析
# --------------------------------------------------------------------------- #

def read_opf(zf):
    data = zf.read("META-INF/container.xml")
    root = ET.fromstring(data)
    for rf in root.iter("{%s}rootfile" % CONTAINER_NS):
        return rf.get("full-path")
    raise RuntimeError("container.xml 里没有 rootfile")


def read_spine(zf, opf_path):
    """
    返回 (spine_hrefs, skipped)
    spine_hrefs: 相对 EPUB 根目录的 href 列表（spine 顺序）
    skipped:     被排除的 spine 项 [{"href":..., "reason":...}]
    """
    opf_dir = os.path.dirname(opf_path).replace("\\", "/")
    root = ET.fromstring(zf.read(opf_path))

    manifest = {}
    for item in root.iter("{%s}item" % OPF_NS):
        iid = item.get("id")
        href = item.get("href")
        if not iid or not href:
            continue
        full = (opf_dir + "/" + href) if opf_dir else href
        manifest[iid] = {
            "href": full,
            "properties": (item.get("properties") or ""),
            "media_type": item.get("media-type") or "",
        }

    hrefs = []
    skipped = []
    for itemref in root.iter("{%s}itemref" % OPF_NS):
        idref = itemref.get("idref")
        entry = manifest.get(idref)
        if entry is None:
            continue
        props = entry["properties"].split()
        if "nav" in props:
            skipped.append({"href": entry["href"], "reason": "navigation document (properties=nav)"})
            continue
        if (itemref.get("linear") or "yes") == "no":
            skipped.append({"href": entry["href"], "reason": "linear=no (non-linear spine item)"})
            continue
        hrefs.append(entry["href"])
    return hrefs, skipped


def collect_block_elements(el, out):
    """前序收集所有 block 元素（含嵌套），保持文档顺序"""
    for child in el:
        lt = local_name(child.tag)
        if lt in DROP_TAGS:
            continue
        if lt in BLOCK_TAGS:
            out.append(child)
        collect_block_elements(child, out)


def gather_block_text(block_el):
    """
    取一个 block 的渲染后文本 + 每个字符归属的元素（用于 crossesInlineTag 判定）。
    - inline 标签边界【不】插空格：ob<em>st</em>inate -> "obstinate"（浏览器行为）
    - 嵌套 block：只留一个换行分隔，不递归（其内容由它自己那个 block 负责）
    - <br> 视为空白
    """
    chars = []
    owners = []

    def add(text, owner):
        if text:
            for _ch in text:
                chars.append(_ch)
                owners.append(owner)

    def rec(e):
        add(e.text, e)
        for c in e:
            lt = local_name(c.tag)
            if lt in DROP_TAGS:
                if c.tail:
                    add(c.tail, e)
                continue
            if lt in BREAK_TAGS:
                add(" ", e)
                if c.tail:
                    add(c.tail, e)
                continue
            if lt in BLOCK_TAGS:
                add("\n", e)
                if c.tail:
                    add(c.tail, e)
                continue
            rec(c)
            if c.tail:
                add(c.tail, e)

    rec(block_el)
    raw = "".join(chars)
    text, owner_idx = collapse_ws(raw, owners)
    mapped_owners = [owners[i] for i in owner_idx]
    return text, mapped_owners


def split_sentences(text):
    """返回 [(start, end, sentence_text)]，句子已 strip"""
    spans = []
    pos = 0
    for m in SENT_END_RE.finditer(text):
        spans.append((pos, m.end()))
        pos = m.end()
    if pos < len(text):
        spans.append((pos, len(text)))
    out = []
    for s, e in spans:
        seg = text[s:e].strip()
        if not seg:
            continue
        ls = text.find(seg, s)
        out.append((ls, ls + len(seg), seg))
    return out


def extract_document(zf, href):
    data = zf.read(href)
    root = ET.fromstring(data)
    if local_name(root.tag) != "html":
        raise RuntimeError("%s: 根元素不是 html" % href)

    body = None
    for c in root:
        if local_name(c.tag) == "body":
            body = c
            break
    if body is None:
        return []

    blocks = []
    collect_block_elements(body, blocks)

    result = []
    for b in blocks:
        text, owners = gather_block_text(b)
        if not text:
            continue
        result.append({"text": text, "owners": owners, "sentences": split_sentences(text)})
    return result


# --------------------------------------------------------------------------- #
# real 语料：选词
# --------------------------------------------------------------------------- #

def book_tokens(href_blocks):
    toks = []
    for spine_idx, href, blocks in href_blocks:
        for b_idx, blk in enumerate(blocks):
            for m in TOKEN_RE.finditer(blk["text"]):
                toks.append((spine_idx, href, b_idx, m.start(), m.group(0)))
    return toks


def pick_occurrences(toks, wanted, per_href_cap):
    seen = Counter()
    picked = []
    for t in toks:
        low = t[4].lower()
        if low not in wanted:
            continue
        key = (t[1], low)
        if seen[key] >= per_href_cap:
            continue
        seen[key] += 1
        picked.append(t)
    return picked


def fallback_words(toks, limit_count):
    freq = Counter()
    first_idx = {}
    for i, t in enumerate(toks):
        low = t[4].lower()
        if len(low) < MIN_FALLBACK_LEN or not low.isalpha():
            continue
        freq[low] += 1
        if low not in first_idx:
            first_idx[low] = i
    cands = sorted(freq.keys(), key=lambda w: (-freq[w], first_idx[w]))
    return cands, freq


def build(fixtures_dir):
    all_words = []
    per_book = OrderedDict()
    skipped_all = []

    for book_id in BOOKS:
        path = os.path.join(fixtures_dir, book_id + ".epub")
        if not os.path.exists(path):
            raise RuntimeError("缺少语料: %s" % path)

        with zipfile.ZipFile(path) as zf:
            opf_path = read_opf(zf)
            spine_hrefs, skipped = read_spine(zf, opf_path)
            for s in skipped:
                skipped_all.append({"bookId": book_id, "href": s["href"], "reason": s["reason"]})

            href_blocks = []
            for spine_idx, href in enumerate(spine_hrefs):
                href_blocks.append((spine_idx, href, extract_document(zf, href)))

        toks = book_tokens(href_blocks)

        target_set = set(TARGET_WORDS)
        target_hits = sum(1 for t in toks if t[4].lower() in target_set)

        if target_hits > 0:
            rule = "fixed-target-wordlist (%d unique words)" % len(TARGET_WORDS)
            picked = pick_occurrences(toks, target_set, MAX_PER_WORD_PER_HREF)
        else:
            rule = ("fallback: most-frequent distinct pure-alpha tokens with len>=5 "
                    "(fixed wordlist had 0 hits in this book)")
            cands, _freq = fallback_words(toks, MAX_PER_BOOK)
            picked = []
            for w in cands:
                picked.extend(pick_occurrences(toks, {w}, MAX_PER_WORD_PER_HREF))
                if len(picked) >= MAX_PER_BOOK:
                    break

        picked.sort(key=lambda t: (t[0], t[2], t[3]))
        picked = picked[:MAX_PER_BOOK]

        blocks_by_href = {href: blocks for _i, href, blocks in href_blocks}
        doc_seen = Counter()
        book_entries = []
        cross_inline = 0

        for spine_idx, href, b_idx, off, surface in picked:
            blk = blocks_by_href[href][b_idx]
            text = blk["text"]
            owners = blk["owners"]
            end = off + len(surface)

            before_start = max(0, off - CONTEXT_CHARS)
            after_end = min(len(text), end + CONTEXT_CHARS)

            uniq_owners = {id(o) for o in owners[off:end]}
            crosses = len(uniq_owners) > 1
            if crosses:
                cross_inline += 1

            sentence = ""
            for s, e, stxt in blk["sentences"]:
                if s <= off < e:
                    sentence = stxt
                    break
            if not sentence:
                sentence = text

            entry = OrderedDict()
            entry["id"] = ""
            entry["bookId"] = book_id
            entry["href"] = href
            entry["ordinalInHref"] = doc_seen[href]
            doc_seen[href] += 1
            entry["surface"] = surface
            entry["before"] = text[before_start:off]
            entry["highlight"] = surface
            entry["after"] = text[end:after_end]
            entry["sentence"] = sentence
            entry["crossesInlineTag"] = crosses
            # 真实语料没有任何高风险构造：crossesInlineTag 全 false，故统一标 baseline
            entry["riskCategory"] = "baseline"
            entry["expectedToFail"] = False
            book_entries.append(entry)

        per_book[book_id] = {
            "rule": rule,
            "targetWordlistHits": target_hits,
            "spineDocs": list(spine_hrefs),
            "entries": len(book_entries),
            "crossInline": cross_inline,
            "renderedChars": sum(len(b["text"]) for bl in blocks_by_href.values() for b in bl),
        }
        all_words.extend(book_entries)

    if len(all_words) > MAX_TOTAL:
        all_words = all_words[:MAX_TOTAL]

    for i, w in enumerate(all_words, start=1):
        w["id"] = "w%03d" % i

    return all_words, per_book, skipped_all


def render_real(fixtures_dir):
    words, per_book, skipped = build(fixtures_dir)

    cross_total = sum(v["crossInline"] for v in per_book.values())
    n = len(words)
    notes = []
    notes.append(
        "固定目标词表 %d 个唯一词（派单给的 24 个里 plausible 重复一次，已去重）；"
        "3 本书的渲染文本中命中数均为 0，故全部书都走了 fallback 规则（按频次取 len>=5 的纯字母词）。"
        % len(TARGET_WORDS)
    )
    notes.append(
        "epub3-reflowable 的 nav.xhtml 在 OPF 里 properties=\"nav\" 但同时出现在 <spine> 中；"
        "按派单『不要处理导航文档』显式排除（见 meta.excludedSpineItems）。"
        "注意：Readium 仍可能把它算进实际阅读顺序（Readium 的 readingOrder 来自 spine，不会因 properties=nav 剔除），"
        "但本真值表不覆盖该文档 —— 即 nav.xhtml 里的词不参与 N=%d 的分母，也不参与 tap 准确率统计。" % n
    )
    notes.append("inline 标签边界不插空格（ob<em>st</em>inate 仍拼成 obstinate），与浏览器一致；块级边界才产空白。")
    notes.append(
        "本语料极小：全书渲染字符数 epub2=%d / epub3=%d / complex=%d，"
        "绝大多数候选词只出现 1 次，故『按频次排序』在同频次下退化为按首次出现顺序（确定性 tie-break）。"
        % (per_book["epub2-reflowable"]["renderedChars"],
           per_book["epub3-reflowable"]["renderedChars"],
           per_book["complex-markup"]["renderedChars"])
    )
    notes.append("before/after 各取 32 字符，已在块级元素（p/h1/aside 等）内裁剪，不会跨段落边界。")
    if cross_total == 0:
        notes.append(
            "crossesInlineTag 全为 false：现有真实语料里没有任何词被 inline 标签切开"
            "（complex-markup 的 <em>/<strong>/<span> 都是整词包裹，未跨词）。"
            "因此这 %d 条【只能证明简单的词能定位】，不能证明 IRM 真会遇到的词能定位；"
            "高风险场景请在 --corpus synthetic 的 high-risk.epub 上补测（两套 JSON schema 完全一致，可共用一个验收矩阵）。" % n
        )
    notes.append("riskCategory 全为 baseline：本表每条都标记为基线样本，expectedToFail 全为 false")

    meta = OrderedDict()
    meta["generatedBy"] = "corpus-agent"
    meta["date"] = "2026-09-14"
    meta["purpose"] = "IRM-005 A1 tap 映射准确率的分母与真值（真实语料基线）"
    meta["corpusKind"] = "real"
    meta["selectionRule"] = (
        "每本书先用固定的 %d 个唯一目标词（obstinate…eloquent，plausible 去重）；命中数为 0 时退化为"
        "『按出现频次取该书渲染文本中频次最高的、长度 >= 5 的纯字母词』。"
        "限额：每个 (book, href, word) 最多 %d 次，每本书最多 %d 条，三本合计上限 %d。"
        % (len(TARGET_WORDS), MAX_PER_WORD_PER_HREF, MAX_PER_BOOK, MAX_TOTAL)
    )
    meta["books"] = BOOKS
    meta["totalCount"] = n
    meta["statisticalNote"] = "±1 条 = ±1.6pp，N=64 只能作为可行性判据，不能作为精度估计"
    meta["targetWordlist"] = {
        "inputCount": len(TARGET_WORDS_RAW),
        "uniqueCount": len(TARGET_WORDS),
        "words": TARGET_WORDS,
    }
    meta["perBook"] = OrderedDict(
        (k, OrderedDict([
            ("selectionRule", v["rule"]),
            ("targetWordlistHits", v["targetWordlistHits"]),
            ("spineDocs", v["spineDocs"]),
            ("entryCount", v["entries"]),
            ("crossInlineTagCount", v["crossInline"]),
            ("renderedChars", v["renderedChars"]),
        ])) for k, v in per_book.items()
    )
    meta["excludedSpineItems"] = skipped
    meta["fieldDefinitions"] = FIELD_DEFINITIONS
    meta["riskCategorySummary"] = OrderedDict([
        ("definitions", RISK_CATEGORY_TABLE),
        ("counts", OrderedDict([("baseline", n)])),
    ])
    meta["notes"] = " ".join(notes)

    return OrderedDict([("meta", meta), ("words", words)])


# --------------------------------------------------------------------------- #
# synthetic 语料：内容定义（原创英文短章，CC0）
# --------------------------------------------------------------------------- #
#
# 块表示：(block_id, tag, parts)
#   parts 里的元素：str            -> 纯文本
#                   (tag, inner)  -> <tag>inner</tag>，inner 可以是 str 或嵌套 parts 列表
#
# 所有非 ASCII 字符在写 XHTML 时会转成数字字符引用（&#160; / &#173; / &#8217;），
# 保证 .xhtml 文件是纯 ASCII，避免任何编码环节的意外。

def synth_chapters():
    """返回 [(href, title, [(block_id, tag, parts), ...]), ...]"""
    ch1 = [
        ("b01", "h1", "Lighthouse Notes"),
        ("b02", "p", "Every winter I wrote a small book about the tower, and every winter the sea took it back."),
        ("b03", "h2", "Splits"),
        ("b04", "p", [
            "The fog was ob", ("em", "st"), "inate, the grass stayed ",
            ("strong", "res"), "ilient, and I would ", ("span", "scru"),
            "tinize the horizon until my eyes watered.",
        ]),
        ("b05", "p", [
            "By February I grew rel", ("i", "uc"), "tant to climb, though the lamp was lumi",
            ("b", "nous"), " and the tide left an in", ("em", ["tri", ("i", "cate")]),
            " pattern on the shingle.",
        ]),
        ("b06", "h2", "Fixed Spaces"),
        ("b07", "p", [
            "I logged the light", NBSP, "house lamp in my note", NBSP,
            "book, then turned sea", NBSP, "ward and stepped through the door", NBSP, "way.",
        ]),
        ("b08", "p", [
            "I checked the ", NBSP, "lantern", NBSP, " first, then the ", NBSP,
            "foghorn", NBSP, ", then the ", NBSP, "gulls", NBSP, ", then the ", NBSP,
            "ledger", NBSP, ".",
        ]),
        ("b09", "h2", "Hidden Marks"),
        ("b10", "p", [
            "A light", SHY, "house memo", SHY, "randum, one faded sig", SHY,
            "nal flag, and a keep", SHY, "sake from my aunt.",
        ]),
        ("b11", "h2", "Apostrophes"),
        ("b12", "p", [
            "I don't polish the keeper's brass; I don", RSQ, "t know why, but it", RSQ, "s habit.",
        ]),
        ("b13", "h2", "Compounds"),
        ("b14", "p", [
            "The well-known tower was wind-swept and half-lit, though its state-of-the-art lamp had been fitted in spring.",
        ]),
    ]

    ch2 = [
        ("c01", "h1", "Boundaries"),
        ("c02", "p", "Two short notes about the same words, written twice."),
        ("c03", "p", "The lighthouse is old, the lighthouse is cold, and the lighthouse is mine."),
        ("c04", "p", "A staircase of stone, a staircase of salt, a staircase I climbed for twenty years."),
        ("c05", "h2", "False Joins"),
        ("c06", "p", "The potting shed behind the tower was green"),
        ("c07", "p", "house glass, stacked and cracked, waiting for spring."),
        ("c08", "p", "The path down to the cove was sand"),
        ("c09", "p", "stone, packed hard by the tide and polished by boots."),
        ("c10", "p", "The old track above the cliff was rail"),
        ("c11", "p", "way iron, rusted to the colour of tea."),
        ("c12", "p", "On the chart the point was land"),
        ("c13", "p", "mark enough for any boat that passed."),
    ]

    return [
        (SYNTH_HREF_CH1, "Lighthouse Notes", ch1),
        (SYNTH_HREF_CH2, "Boundaries", ch2),
    ]


def synth_targets():
    """
    返回目标词清单。
    普通条目: {"kind":"token", "href":..., "blockId":..., "token":..., "occ":0-based, "category":...}
    假匹配条目: {"kind":"phantom", "href":..., "blockIdA":..., "blockIdB":...,
                "firstHalf":..., "secondHalf":..., "category":"crossBlockFalseMatch"}
    """
    t = []

    # --- 1. inline 标签从中间切开 (6) ---
    for bid, tok in [("b04", "obstinate"), ("b04", "resilient"), ("b04", "scrutinize"),
                     ("b05", "reluctant"), ("b05", "luminous"), ("b05", "intricate")]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": bid,
                  "token": tok, "occ": 0, "category": "inlineTagSplit"})

    # --- 2a. NBSP 夹在词中间 (4) ---
    for tok in ["light" + NBSP + "house", "note" + NBSP + "book",
                "sea" + NBSP + "ward", "door" + NBSP + "way"]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": "b07",
                  "token": tok, "occ": 0, "category": "nbspInsideWord"})

    # --- 2b. NBSP 紧贴词的两侧 (4) ---
    for tok in ["lantern", "foghorn", "gulls", "ledger"]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": "b08",
                  "token": tok, "occ": 0, "category": "nbspAroundWord"})

    # --- 3. 软连字符 U+00AD (4) ---
    for tok in ["light" + SHY + "house", "memo" + SHY + "randum",
                "sig" + SHY + "nal", "keep" + SHY + "sake"]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": "b10",
                  "token": tok, "occ": 0, "category": "softHyphen"})

    # --- 4. 撇号变体 (4) ---
    for tok in ["don't", "keeper's", "don" + RSQ + "t", "it" + RSQ + "s"]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": "b12",
                  "token": tok, "occ": 0, "category": "apostrophe"})

    # --- 5. 连字符复合词 (4) ---
    for tok in ["well-known", "wind-swept", "half-lit", "state-of-the-art"]:
        t.append({"kind": "token", "href": SYNTH_HREF_CH1, "blockId": "b14",
                  "token": tok, "occ": 0, "category": "hyphenCompound"})

    # --- 6. 同一段落内重复同一个 surface (6) ---
    for occ in (0, 1, 2):
        t.append({"kind": "token", "href": SYNTH_HREF_CH2, "blockId": "c03",
                  "token": "lighthouse", "occ": occ, "category": "repeatInParagraph"})
    for occ in (0, 1, 2):
        t.append({"kind": "token", "href": SYNTH_HREF_CH2, "blockId": "c04",
                  "token": "staircase", "occ": occ, "category": "repeatInParagraph"})

    # --- 7. 跨块级边界的假匹配 (4) ---
    for a, b, first, second in [("c06", "c07", "green", "house"),
                                ("c08", "c09", "sand", "stone"),
                                ("c10", "c11", "rail", "way"),
                                ("c12", "c13", "land", "mark")]:
        t.append({"kind": "phantom", "href": SYNTH_HREF_CH2, "blockIdA": a, "blockIdB": b,
                  "firstHalf": first, "secondHalf": second, "category": "crossBlockFalseMatch"})

    return t


# --------------------------------------------------------------------------- #
# synthetic 语料：XHTML / EPUB 生成
# --------------------------------------------------------------------------- #

def xhtml_escape(s):
    """转义 & < >，并把所有非 ASCII 字符转成数字字符引用。"""
    out = []
    for ch in s:
        if ch == "&":
            out.append("&amp;")
        elif ch == "<":
            out.append("&lt;")
        elif ch == ">":
            out.append("&gt;")
        elif ord(ch) < 128:
            out.append(ch)
        else:
            out.append("&#%d;" % ord(ch))
    return "".join(out)


def render_parts(parts):
    """parts -> XHTML 字符串"""
    if isinstance(parts, str):
        return xhtml_escape(parts)
    out = []
    for p in parts:
        if isinstance(p, str):
            out.append(xhtml_escape(p))
        else:
            tag, inner = p
            out.append("<%s>%s</%s>" % (tag, render_parts(inner), tag))
    return "".join(out)


def synth_xhtml(title, blocks):
    body = []
    for _bid, tag, parts in blocks:
        body.append("  <%s>%s</%s>" % (tag, render_parts(parts), tag))
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"'
        ' xml:lang="en" lang="en">\n'
        "<head>\n"
        '  <meta charset="utf-8" />\n'
        "  <title>%s</title>\n"
        "</head>\n"
        "<body>\n%s\n</body>\n</html>\n" % (xhtml_escape(title), "\n".join(body))
    ).encode("ascii")


SYNTH_MODIFIED = "2026-09-14T00:00:00Z"
SYNTH_IDENTIFIER = "urn:uuid:3f2c1d4e-5b6a-4798-8c1d-0e9f2a3b4c5d"


def synth_opf():
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<package xmlns="http://www.idpf.org/2007/opf" version="3.0"'
        ' unique-identifier="pub-id" xml:lang="en">\n'
        '  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">\n'
        '    <dc:identifier id="pub-id">%s</dc:identifier>\n'
        "    <dc:title>IRM High-Risk Word Locator Corpus</dc:title>\n"
        "    <dc:language>en</dc:language>\n"
        "    <dc:creator>corpus-agent (IRM project)</dc:creator>\n"
        "    <dc:rights>CC0 1.0 Universal (public domain dedication). "
        "All chapter text is original, written for this corpus.</dc:rights>\n"
        '    <meta property="dcterms:modified">%s</meta>\n'
        "  </metadata>\n"
        "  <manifest>\n"
        '    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>\n'
        '    <item id="c1" href="ch01-splits.xhtml" media-type="application/xhtml+xml"/>\n'
        '    <item id="c2" href="ch02-boundaries.xhtml" media-type="application/xhtml+xml"/>\n'
        "  </manifest>\n"
        "  <spine>\n"
        '    <itemref idref="nav"/>\n'
        '    <itemref idref="c1"/>\n'
        '    <itemref idref="c2"/>\n'
        "  </spine>\n"
        "</package>\n" % (SYNTH_IDENTIFIER, SYNTH_MODIFIED)
    ).encode("ascii")


def synth_nav():
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"'
        ' xml:lang="en" lang="en">\n'
        "<head>\n"
        '  <meta charset="utf-8" />\n'
        "  <title>Navigation</title>\n"
        "</head>\n"
        "<body>\n"
        '  <nav epub:type="toc" id="toc">\n'
        "    <h1>Contents</h1>\n"
        "    <ol>\n"
        '      <li><a href="ch01-splits.xhtml">Lighthouse Notes</a></li>\n'
        '      <li><a href="ch02-boundaries.xhtml">Boundaries</a></li>\n'
        "    </ol>\n"
        "  </nav>\n"
        "</body>\n</html>\n"
    ).encode("ascii")


def synth_container():
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0">\n'
        "  <rootfiles>\n"
        '    <rootfile full-path="OEBPS/content.opf"'
        ' media-type="application/oebps-package+xml"/>\n'
        "  </rootfiles>\n"
        "</container>\n"
    ).encode("ascii")


def synth_epub_bytes():
    """确定性生成 EPUB 字节流：固定顺序、固定时间戳、固定压缩方式。"""
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        # mimetype 必须是第一个条目且不压缩
        zi = zipfile.ZipInfo("mimetype", date_time=(1980, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_STORED
        zi.external_attr = 0o644 << 16
        z.writestr(zi, b"application/epub+zip")

        files = [
            ("META-INF/container.xml", synth_container()),
            ("OEBPS/content.opf", synth_opf()),
            ("OEBPS/nav.xhtml", synth_nav()),
        ]
        for href, title, blocks in synth_chapters():
            fname = href.split("/", 1)[1]
            files.append((href, synth_xhtml(title, blocks)))

        for name, data in files:
            zi = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            zi.compress_type = zipfile.ZIP_DEFLATED
            zi.external_attr = 0o644 << 16
            z.writestr(zi, data)
    return buf.getvalue()


# --------------------------------------------------------------------------- #
# synthetic 语料：真值表构建
# --------------------------------------------------------------------------- #

def synth_load_blocks(epub_path):
    """
    打开已生成的 EPUB，按与 real 语料完全相同的渲染管线取出块文本。
    返回 (blocks_by_href(OrderedDict), excluded)
    """
    blocks_by_href = OrderedDict()
    excluded = []
    with zipfile.ZipFile(epub_path) as zf:
        opf_path = read_opf(zf)
        spine_hrefs, skipped = read_spine(zf, opf_path)
        for s in skipped:
            excluded.append({"bookId": SYNTH_BOOK_ID, "href": s["href"], "reason": s["reason"]})
        for href in spine_hrefs:
            blocks_by_href[href] = extract_document(zf, href)
    return blocks_by_href, excluded


def tag_blocks_with_ids(blocks_by_href):
    """给合成语料的块打上 blockId（按文档顺序套用 spec 里的 id，用于定位/排序）。"""
    spec = {}
    for href, _title, blocks in synth_chapters():
        spec[href] = [bid for bid, _tag, _parts in blocks]
        # nav 不在 spec 里（已被排除）
    for href, blocks in blocks_by_href.items():
        ids = spec.get(href)
        if ids is None:
            continue
        for i, b in enumerate(blocks):
            b["blockIndex"] = i
            b["blockId"] = ids[i] if i < len(ids) else None


def build_synthetic_entries(epub_path):
    blocks_by_href, excluded = synth_load_blocks(epub_path)
    tag_blocks_with_ids(blocks_by_href)

    href_order = list(blocks_by_href.keys())
    by_id = {}
    for href, blocks in blocks_by_href.items():
        for b in blocks:
            if b.get("blockId"):
                by_id[(href, b["blockId"])] = b

    entries = []   # 临时结构，最后统一编号/排序

    for spec in synth_targets():
        href = spec["href"]
        category = spec["category"]

        if spec["kind"] == "token":
            blk = by_id[(href, spec["blockId"])]
            text = blk["text"]
            hits = [(m.start(), m.end(), m.group(0))
                    for m in SYNTH_TOKEN_RE.finditer(text)
                    if m.group(0) == spec["token"]]
            if len(hits) <= spec["occ"]:
                raise RuntimeError("合成语料里找不到第 %d 个 %r（block %s，实际 %d 个）"
                                   % (spec["occ"], spec["token"], spec["blockId"], len(hits)))
            off, end, surface = hits[spec["occ"]]

            before_start = max(0, off - CONTEXT_CHARS)
            after_end = min(len(text), end + CONTEXT_CHARS)
            uniq_owners = {id(o) for o in blk["owners"][off:end]}

            sentence = ""
            for s, e, stxt in blk["sentences"]:
                if s <= off < e:
                    sentence = stxt
                    break
            if not sentence:
                sentence = text

            entries.append({
                "href": href,
                "sortKey": (href_order.index(href), blk["blockIndex"], off),
                "surface": surface,
                "before": text[before_start:off],
                "highlight": surface,
                "after": text[end:after_end],
                "sentence": sentence,
                "crossesInlineTag": len(uniq_owners) > 1,
                "category": category,
                "expectedToFail": False,
                "_blockText": text,
                "_offset": off,
            })

        else:  # phantom
            ba = by_id[(href, spec["blockIdA"])]
            bb = by_id[(href, spec["blockIdB"])]
            ta, tb = ba["text"], bb["text"]
            fh, sh = spec["firstHalf"], spec["secondHalf"]

            if not ta.endswith(fh):
                raise RuntimeError("phantom: 块 %s 不以 %r 结尾（实际结尾 %r）"
                                   % (spec["blockIdA"], fh, ta[-12:]))
            if not tb.startswith(sh):
                raise RuntimeError("phantom: 块 %s 不以 %r 开头（实际开头 %r）"
                                   % (spec["blockIdB"], sh, tb[:12]))

            pos_a = len(ta) - len(fh)
            before = ta[max(0, pos_a - CONTEXT_CHARS):pos_a]
            after = tb[len(sh):len(sh) + CONTEXT_CHARS]
            surface = fh + sh          # 该词在真实 DOM 里【不存在】
            sentence = before + surface + after

            entries.append({
                "href": href,
                "sortKey": (href_order.index(href), ba["blockIndex"], pos_a),
                "surface": surface,
                "before": before,
                "highlight": surface,
                "after": after,
                "sentence": sentence,
                "crossesInlineTag": False,
                "category": category,
                "expectedToFail": True,
                "_blockText": None,
                "_offset": pos_a,
                "_a": ta, "_b": tb, "_fh": fh, "_sh": sh,
            })

    entries.sort(key=lambda e: e["sortKey"])

    words = []
    per_href = Counter()
    for i, e in enumerate(entries, start=1):
        w = OrderedDict()
        w["id"] = "s%03d" % i
        w["bookId"] = SYNTH_BOOK_ID
        w["href"] = e["href"]
        w["ordinalInHref"] = per_href[e["href"]]
        per_href[e["href"]] += 1
        w["surface"] = e["surface"]
        w["before"] = e["before"]
        w["highlight"] = e["highlight"]
        w["after"] = e["after"]
        w["sentence"] = e["sentence"]
        w["crossesInlineTag"] = e["crossesInlineTag"]
        w["riskCategory"] = e["category"]
        w["expectedToFail"] = e["expectedToFail"]
        words.append(w)

    return words, entries, blocks_by_href, excluded


def render_synthetic(epub_path):
    words, entries, blocks_by_href, excluded = build_synthetic_entries(epub_path)

    counts = Counter(w["riskCategory"] for w in words)
    n = len(words)
    cross_inline = sum(1 for w in words if w["crossesInlineTag"])
    n_fail = sum(1 for w in words if w["expectedToFail"])
    rendered_chars = sum(len(b["text"]) for bl in blocks_by_href.values() for b in bl)
    surfaces = list(OrderedDict.fromkeys(w["surface"] for w in words))

    notes = []
    notes.append(
        "合成语料 high-risk.epub：EPUB3、reflowable、CC0 1.0，两章英文短文均为 corpus-agent 原创，"
        "不复制任何现成文本。存在的唯一目的是把 Readium 模糊文本匹配最容易翻车的构造显式摆出来。"
    )
    notes.append(
        "为什么必须做：Readium 3.0.0 的 Decoration 定位是 JS 在 DOM 里拿 before/highlight/after 做模糊匹配"
        "（bitap/编辑距离）。被 inline 标签从中间切开的词（如 ob<em>st</em>inate）DOM 文本节点是碎的，"
        "是匹配失败风险最高的一类，而真实语料里这类 case 为 0。若只跑真实语料的 N=64 得 100% 就下 GO，"
        "只能证明『简单的词能定位』，不能证明『IRM 真会遇到的词能定位』。"
    )
    notes.append(
        "surface/highlight 是 DOM textContent 的【原样】切片，未做视觉规范化："
        "含 U+00A0 的 slice 会带 U+00A0，含 U+00AD 的 slice 会带 U+00AD（软连字符视觉上不可见，"
        "但 textContent 里有，Readium 的匹配就是打在 textContent 上）。"
        "若下游想额外测『规范化后的匹配』，需要另开一轮变体，本表不提供。"
    )
    notes.append(
        "连字符复合词（well-known / state-of-the-art）本表【算一个词】：highlight 含 ASCII 连字符。"
        "理由：读者点按复合词时期望拿到整体。已知代价：UAX#29 分词器会把它切成 well / known；"
        "若 IRM 的最终分词口径是『按连字符切』，这 4 条需要重生成 —— 见『需编排层决策』。"
    )
    notes.append(
        "crossBlockFalseMatch（%d 条）是【故意的越界探针】：highlight 由前一段的尾词 + 后一段的首词拼成"
        "（green|house、sand|stone、rail|way、land|mark），该词在真实 DOM 里根本不存在；"
        "before 取自前一段、after 取自后一段，因此 before+highlight+after 不是任何单个块级元素的子串。"
        "这些条目 expectedToFail=true，验收判据取反：Readium 【定位不到】才算通过；"
        "若定位到了 = 越界误匹配，应记为缺陷而不是真值表 bug。" % counts["crossBlockFalseMatch"]
    )
    notes.append(
        "ordinalInHref 与 real 语料口径完全一致：在 (bookId, href) 内按文档顺序的 0-based 序号，"
        "不是『该 surface 第几次出现』。ch02 里 lighthouse/staircase 各出现 3 次，序号仍连续编号不跳号，"
        "正是用来验证 ordinal 定位稳不稳的。"
    )
    notes.append(
        "nav.xhtml 带 properties=\"nav\" 且在 <spine> 中，已按与 real 语料相同的规则排除"
        "（见 meta.excludedSpineItems）。同样地：Readium 仍可能把它算进实际阅读顺序，但本真值表不覆盖该文档。"
    )
    notes.append(
        "before/after 各取 %d 字符；除 crossBlockFalseMatch 外，均在单个块级元素内裁剪，不跨块边界。" % CONTEXT_CHARS
    )

    meta = OrderedDict()
    meta["generatedBy"] = "corpus-agent"
    meta["date"] = "2026-09-14"
    meta["purpose"] = "IRM-005 A1 tap 映射准确率的高风险构造真值（合成语料，与 real 语料 schema 完全一致）"
    meta["corpusKind"] = "synthetic"
    meta["selectionRule"] = (
        "手工设计的目标词清单（%d 条），每条对应派单表格里的一类高风险构造，每类至少 %d 个实例；"
        "不是按频次自动选的。surface 用渲染后 textContent 的正则 "
        "[A-Za-z]+(?:[-'\\u2019\\u00a0\\u00ad][A-Za-z]+)* 切出，"
        "即把连字符/撇号/右单引号/NBSP/软连字符都当作【词内连接符】。"
        % (n, MIN_PER_CATEGORY)
    )
    meta["books"] = [SYNTH_BOOK_ID]
    meta["totalCount"] = n
    meta["statisticalNote"] = (
        "±1 条 = ±%.1fpp，N=%d；与 real 语料一样只能作为可行性判据，不能作为精度估计。"
        "本表按类别分层，应【分类别】看通过率再下结论，不要只看总数。" % (100.0 / n, n)
    )
    meta["targetWordlist"] = {
        "inputCount": len(surfaces),
        "uniqueCount": len(surfaces),
        "words": surfaces,
    }
    meta["perBook"] = OrderedDict([(SYNTH_BOOK_ID, OrderedDict([
        ("selectionRule", "hand-authored high-risk target list (no auto frequency fallback)"),
        ("targetWordlistHits", n),
        ("spineDocs", list(blocks_by_href.keys())),
        ("entryCount", n),
        ("crossInlineTagCount", cross_inline),
        ("renderedChars", rendered_chars),
    ]))])
    meta["excludedSpineItems"] = excluded
    meta["fieldDefinitions"] = FIELD_DEFINITIONS
    meta["riskCategorySummary"] = OrderedDict([
        ("definitions", RISK_CATEGORY_TABLE),
        ("counts", OrderedDict((k, counts[k]) for k in RISK_CATEGORY_TABLE if counts[k])),
    ])
    meta["notes"] = " ".join(notes)

    return OrderedDict([("meta", meta), ("words", words)]), entries, blocks_by_href


# --------------------------------------------------------------------------- #
# 自校验
# --------------------------------------------------------------------------- #

class Checker:
    def __init__(self):
        self.total = 0
        self.passed = 0
        self.failures = []

    def check(self, cond, label):
        self.total += 1
        if cond:
            self.passed += 1
        else:
            self.failures.append(label)
        return bool(cond)


def verify_synthetic(epub_path, doc):
    """
    对 expected-words-synthetic.json 做一致性自校验。
    返回 (checker, detail)
    """
    ck = Checker()
    words = doc["words"]
    _doc2, entries, blocks_by_href = render_synthetic(epub_path)

    href_order = list(blocks_by_href.keys())
    detail = {"perCategory": Counter(w["riskCategory"] for w in words)}

    # --- 每条：定位 + 上下文 + token + 标志位 ---
    for w, e in zip(words, entries):
        tag = "%s[%s]" % (w["id"], w["riskCategory"])
        ctx = w["before"] + w["highlight"] + w["after"]

        ck.check(w["surface"] == w["highlight"], tag + ": surface != highlight")
        ck.check(w["riskCategory"] in RISK_CATEGORY_TABLE, tag + ": 未知 riskCategory")
        ck.check(len(w["before"]) <= CONTEXT_CHARS, tag + ": before 超过 32 字符")
        ck.check(len(w["after"]) <= CONTEXT_CHARS, tag + ": after 超过 32 字符")

        if w["expectedToFail"]:
            # 假匹配：必须在任何单个块里都拼不出来
            ck.check(w["riskCategory"] == "crossBlockFalseMatch", tag + ": expectedToFail 但类别不是假匹配")
            found_in_one_block = any(ctx in b["text"]
                                     for bl in blocks_by_href.values() for b in bl)
            ck.check(not found_in_one_block, tag + ": 越界条件不成立（竟能在单块内拼出）")
            ta, tb = e["_a"], e["_b"]
            ck.check(ta.endswith(e["_fh"]) and (len(ta) == len(e["_fh"]) or not ta[-(len(e["_fh"]) + 1)].isalpha()),
                     tag + ": 前半不在块 A 末尾")
            ck.check(tb.startswith(e["_sh"]) and (len(tb) == len(e["_sh"]) or not tb[len(e["_sh"])].isalpha()),
                     tag + ": 后半不在块 B 开头")
        else:
            ck.check(w["expectedToFail"] is False, tag + ": 非假匹配条目 expectedToFail 应为 false")
            text = e["_blockText"]
            ck.check(ctx in text, tag + ": before+highlight+after 不是块文本的子串（越界或裁剪错）")
            off = text.find(ctx) + len(w["before"])
            got = SYNTH_TOKEN_RE.match(text, off)
            ck.check(got is not None and got.group(0) == w["highlight"],
                     tag + ": 该偏移处切出的 token 不是 highlight")
            ck.check(off == e["_offset"], tag + ": 定位偏移与构建时不一致")

    # --- ordinal 连续且与文档顺序一致 ---
    per_href = OrderedDict()
    for w, e in zip(words, entries):
        per_href.setdefault(w["href"], []).append((w, e))
    for href, items in per_href.items():
        keys = [e["sortKey"] for _w, e in items]
        ck.check(keys == sorted(keys), "%s: JSON 里的条目顺序不是文档顺序" % href)
        ords = [w["ordinalInHref"] for w, _e in items]
        ck.check(ords == list(range(len(items))),
                 "%s: ordinalInHref 不是 0..n-1 连续（实际 %s）" % (href, ords))

    # --- 每类实例数 >= MIN_PER_CATEGORY ---
    for cat in RISK_CATEGORY_TABLE:
        if cat == "baseline":
            continue
        c = detail["perCategory"][cat]
        ck.check(c >= MIN_PER_CATEGORY,
                 "类别 %s 只有 %d 个实例（要求 >= %d）" % (cat, c, MIN_PER_CATEGORY))
    for cat in detail["perCategory"]:
        ck.check(cat in RISK_CATEGORY_TABLE, "出现了未登记的类别 %s" % cat)

    # --- 文档级 ---
    ck.check(doc["meta"]["totalCount"] == len(words), "meta.totalCount 与实际条数不符")
    ck.check(len(set(w["id"] for w in words)) == len(words), "id 有重复")
    ck.check(all(w["bookId"] == SYNTH_BOOK_ID for w in words), "bookId 不统一")
    ck.check(sum(1 for w in words if w["crossesInlineTag"]) ==
             doc["meta"]["perBook"][SYNTH_BOOK_ID]["crossInlineTagCount"],
             "crossInlineTagCount 统计不符")

    return ck, detail


# --------------------------------------------------------------------------- #
# 输出 / 主流程
# --------------------------------------------------------------------------- #

def dump(doc):
    s = io.StringIO()
    json.dump(doc, s, ensure_ascii=False, indent=2, sort_keys=False)
    return s.getvalue() + "\n"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--corpus", choices=["real", "synthetic"], default="real")
    ap.add_argument("--fixtures", default=DEFAULT_FIXTURES_DIR)
    ap.add_argument("--synthetic-dir", default=DEFAULT_SYNTH_DIR)
    ap.add_argument("--out", default=None)
    ap.add_argument("--build-epub", action="store_true",
                    help="(synthetic) 重新生成 high-risk.epub")
    ap.add_argument("--self-check", action="store_true")
    args = ap.parse_args()

    if args.corpus == "real":
        out = args.out or DEFAULT_OUT
        text = dump(render_real(args.fixtures))
        out_dir = os.path.dirname(os.path.abspath(out))
        if out_dir and not os.path.isdir(out_dir):
            os.makedirs(out_dir)
        with open(out, "w", encoding="utf-8", newline="\n") as f:
            f.write(text)

        print("wrote %s  (sha256=%s)" % (out, sha256_hex(text.encode("utf-8"))))
        doc = json.loads(text)
        print("totalCount = %d" % doc["meta"]["totalCount"])
        for b, v in doc["meta"]["perBook"].items():
            print("  %-18s entries=%-3d crossInline=%d hits=%d rule=%s"
                  % (b, v["entryCount"], v["crossInlineTagCount"],
                     v["targetWordlistHits"], v["selectionRule"]))

        if args.self_check:
            again = dump(render_real(args.fixtures))
            print("self-check JSON: %s" % ("IDENTICAL" if again == text else "DIFFERENT !!"))
            if again != text:
                return 1
        return 0

    # ---------------- synthetic ---------------- #
    syn_dir = os.path.abspath(args.synthetic_dir)
    if not os.path.isdir(syn_dir):
        os.makedirs(syn_dir)
    epub_path = os.path.join(syn_dir, SYNTH_EPUB_NAME)
    out = args.out or os.path.join(syn_dir, SYNTH_OUT_NAME)

    if args.build_epub or not os.path.exists(epub_path):
        data1 = synth_epub_bytes()
        data2 = synth_epub_bytes()
        h1, h2 = sha256_hex(data1), sha256_hex(data2)
        print("epub determinism: %s (%s)" % ("IDENTICAL" if h1 == h2 else "DIFFERENT !!", h1))
        if h1 != h2:
            return 1
        with open(epub_path, "wb") as f:
            f.write(data1)
        print("wrote %s  (%d bytes, sha256=%s)" % (epub_path, len(data1), h1))

    with open(epub_path, "rb") as f:
        disk = f.read()
    print("epub on disk     : sha256=%s" % sha256_hex(disk))

    doc, _entries, _blocks = render_synthetic(epub_path)
    text = dump(doc)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print("wrote %s  (sha256=%s)" % (out, sha256_hex(text.encode("utf-8"))))
    print("totalCount = %d" % doc["meta"]["totalCount"])

    # 自校验
    ck, detail = verify_synthetic(epub_path, doc)
    print("--- per riskCategory ---")
    for cat in RISK_CATEGORY_TABLE:
        c = detail["perCategory"].get(cat, 0)
        if c:
            row = RISK_CATEGORY_TABLE[cat]["tableRow"]
            print("  %-22s row=%d  n=%d" % (cat, row, c))
    print("--- self-verification ---")
    print("  %d/%d checks passed" % (ck.passed, ck.total))
    for f_ in ck.failures[:20]:
        print("  FAIL: %s" % f_)

    if args.self_check:
        again = dump(render_synthetic(epub_path)[0])
        print("self-check JSON: %s" % ("IDENTICAL" if again == text else "DIFFERENT !!"))
        if again != text:
            return 1

    return 0 if ck.passed == ck.total else 1


if __name__ == "__main__":
    sys.exit(main())
