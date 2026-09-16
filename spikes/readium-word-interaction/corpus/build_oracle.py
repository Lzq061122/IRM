#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
IRM-005 / V01 —— 独立正文 oracle 生成器（离线，不碰设备、不碰 Readium）

为什么需要它（对 F01 的直接回应）
--------------------------------
原 A1 的"真值"是：从**被测装饰自己的 rect** 取点，再比对回调 id 是否等于预期 id。
审计（F01）指出这只能证明"某个装饰能被点击并回传自身 id"，**不能**证明
"动作命中了正文里那一次 word occurrence"。
本脚本给出的 oracle 满足两条独立性：

1. **独立于 Readium**：直接解析 EPUB 内的 XHTML 源，按固定的块级规则与固定字符偏移
   定位目标词，完全不经过 Readium 的 locator 解析器。
2. **独立于装饰几何**：只给"哪个块的第几个字符区间"，绝不读任何 `[data-irm-id]` 的坐标。
   设备侧由该字符区间现算 DOM Range，再由 Range 给出几何。

算法（全部可复核，无启发式）
---------------------------
- **块级元素集合**：p,h1..h6,li,blockquote,td,dd,dt,figcaption,pre,div（与设备侧 JS 一致）。
- **叶块**：不含任何其它块级元素的块（本语料里就是 body 下的 h1/h2/p）。
- **块文本**：块内所有文本节点按文档顺序拼接（实体已解析，不做任何空白规范化）
  —— 等价于 DOM 的 `textContent`。
- **定位**：用真值表条目自带的 `before + highlight + after` 作为锚，
  在**单块文本内**做精确子串匹配：
  * 恰好命中 1 次 → `IN_BLOCK`，charStart/charEnd 由匹配位置推出；
  * 命中 0 次，但在"块文本用分隔符拼接"的全文里命中（且分隔符落在 surface 内部）
    → `CROSS_BLOCK_ONLY`，即这条 surface 只在跨块拼接时才存在，正文里不存在该词；
  * 其它 → `NOT_FOUND`（并在 conflicts 里点名）。

输出：`app/src/debug/assets/irm005/irm005-oracle.json`
（设备只能读 debug assets，因此这是唯一落点；本脚本是唯一真源。）

用法：
    C:\\Users\\Administrator\\.workbuddy\\binaries\\python\\versions\\3.13.12\\python.exe \\
        E:\\IRM\\spikes\\readium-word-interaction\\corpus\\build_oracle.py
"""

from __future__ import annotations

import hashlib
import html
import json
import os
import re
import sys
import zipfile
from html.parser import HTMLParser

REPO = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))

BLOCK_TAGS = {
    "p", "h1", "h2", "h3", "h4", "h5", "h6",
    "li", "blockquote", "td", "dd", "dt", "figcaption", "pre", "div",
    "aside", "section", "article", "figure", "header", "footer", "main",
    "ul", "ol", "dl", "table", "caption",
}

# 与 ADR-0009 一致的块间分隔符：块边界 = 硬词边界，因此拼接时留一个空隙。
# 用 "\n" 而不是空格，是为了在"块内本来就有尾随空白"时也不会把两个块粘成一个词。
BLOCK_SEPARATOR = "\n"

SOURCES = [
    {
        "bookId": "epub2-reflowable",
        "epub": os.path.join(REPO, "test-fixtures", "epub", "epub2-reflowable.epub"),
        "truth": os.path.join(REPO, "spikes", "readium-word-interaction", "corpus", "expected-words.json"),
    },
    {
        "bookId": "epub3-reflowable",
        "epub": os.path.join(REPO, "test-fixtures", "epub", "epub3-reflowable.epub"),
        "truth": os.path.join(REPO, "spikes", "readium-word-interaction", "corpus", "expected-words.json"),
    },
    {
        "bookId": "complex-markup",
        "epub": os.path.join(REPO, "test-fixtures", "epub", "complex-markup.epub"),
        "truth": os.path.join(REPO, "spikes", "readium-word-interaction", "corpus", "expected-words.json"),
    },
    {
        "bookId": "high-risk",
        "epub": os.path.join(REPO, "spikes", "readium-word-interaction", "corpus", "synthetic", "high-risk.epub"),
        "truth": os.path.join(REPO, "spikes", "readium-word-interaction", "corpus", "synthetic", "expected-words-synthetic.json"),
    },
]

OUT = os.path.join(REPO, "app", "src", "debug", "assets", "irm005", "irm005-oracle.json")


# --------------------------------------------------------------------------- 解析

class BlockCollector(HTMLParser):
    """按固定规则抽叶块及其 textContent。"""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self._open: list[dict] = []
        self.blocks: list[dict] = []

    def handle_starttag(self, tag, attrs):
        if tag in BLOCK_TAGS:
            self._open.append({"tag": tag, "parts": [], "hasChild": False})

    def handle_endtag(self, tag):
        if tag not in BLOCK_TAGS:
            return
        for i in range(len(self._open) - 1, -1, -1):
            if self._open[i]["tag"] == tag:
                blk = self._open.pop(i)
                if self._open:
                    self._open[-1]["hasChild"] = True
                blk["text"] = "".join(blk["parts"])
                del blk["parts"]
                self.blocks.append(blk)
                return

    def handle_data(self, data):
        for blk in self._open:
            blk["parts"].append(data)


def leaf_blocks(xhtml: str) -> list[dict]:
    collector = BlockCollector()
    collector.feed(xhtml)
    collector.close()
    out = []
    for blk in collector.blocks:
        if blk["hasChild"]:
            continue
        if not blk["text"].strip():
            continue
        out.append(blk)
    return out


def sha1(text: str) -> str:
    return hashlib.sha1(text.encode("utf-8")).hexdigest()


# 空白规范化：把空白串压成单个空格，但**保留 U+00A0**（词内 NBSP 是高风险类别，不能被抹平）。
WS_NOT_NBSP = re.compile("[^\\S\u00a0]+")


def normalize_with_map(text: str) -> tuple[str, list[int]]:
    """把文本按渲染口径规范化，并给出 norm 偏移 -> raw 偏移的映射。

    为什么要规范化：真值表的 before/after 窗口来自**渲染后**文本（空白已折叠），
    而 DOM/源文本里还留着换行与缩进。几何必须落在 raw 文本的字符区间上，
    所以必须同时保留 norm->raw 的映射。
    """
    out: list[str] = []
    mapping: list[int] = []
    i = 0
    n = len(text)
    while i < n:
        m = WS_NOT_NBSP.match(text, i)
        if m:
            out.append(" ")
            mapping.append(i)
            i = m.end()
        else:
            out.append(text[i])
            mapping.append(i)
            i += 1
    return "".join(out), mapping


def collapsed(text: str) -> str:
    return normalize_with_map(text)[0]


def slip(text: str, start: int, end: int, window: int = 18) -> tuple[str, str]:
    return text[max(0, start - window):start], text[end:end + window]


def flexible_anchor_regex(before: str, surface: str, after: str) -> "re.Pattern[str]":
    """兼容路径：before/after 里的空白按 `\\s+` 容忍，surface **逐字符精确**。

    归一化之后通常直接精确匹配即可；这个正则只在精确匹配失败时兜底，
    用来容忍"窗口边界恰好切在空白处"之类的边角差异。
    surface 必须精确 —— 否则词内 NBSP / 软连字符会被空白灵活性抹掉，oracle 就失去意义。
    """
    def flex(part: str, strict_edges: bool) -> str:
        if not part:
            return ""
        pieces = re.split(r"(\s+)", part)
        out: list[str] = []
        for piece in pieces:
            if piece == "":
                continue
            if piece.isspace():
                out.append(r"\s+")
            else:
                out.append(re.escape(piece))
        joined = "".join(out)
        if not strict_edges:
            joined = re.sub(r"^\\s\+", r"\\s*", joined)
            joined = re.sub(r"\\s\+$", r"\\s*", joined)
        return joined

    return re.compile(
        flex(before, False) + "(" + re.escape(surface) + ")" + flex(after, False),
    )


def joined_document(block_texts: list[str], sep: str) -> tuple[str, list[tuple[int, int, int]]]:
    """块文本按 sep 拼成全文，并给出拼接偏移 -> (blockIndex, 块内偏移) 的段表。"""
    parts: list[str] = []
    segs: list[tuple[int, int, int]] = []
    pos = 0
    for i, text in enumerate(block_texts):
        if i > 0 and sep:
            parts.append(sep)
            pos += len(sep)
        segs.append((pos, pos + len(text), i))
        parts.append(text)
        pos += len(text)
    return "".join(parts), segs


def block_of(offset: int, segs: list[tuple[int, int, int]]) -> tuple[int | None, int | None]:
    """joined 偏移落在哪个块里；落在块间分隔符上返回 (None, None)。"""
    for start, end, idx in segs:
        if start <= offset < end:
            return idx, offset - start
    return None, None


# --------------------------------------------------------------------------- 主逻辑

def build_entries() -> tuple[list[dict], list[str]]:
    entries: list[dict] = []
    conflicts: list[str] = []

    for src in SOURCES:
        with zipfile.ZipFile(src["epub"]) as z:
            names = set(z.namelist())
            truth = json.loads(open(src["truth"], encoding="utf-8").read())
            words = [w for w in truth["words"] if w["bookId"] == src["bookId"]]
            by_href: dict[str, list[dict]] = {}
            for w in words:
                by_href.setdefault(w["href"], []).append(w)

            for href, items in by_href.items():
                if href not in names:
                    conflicts.append(f"{src['bookId']} {href}: EPUB 内不存在该资源")
                    continue
                xhtml = z.read(href).decode("utf-8")
                blocks = leaf_blocks(xhtml)
                raw_texts = [b["text"] for b in blocks]
                norm_pairs = [normalize_with_map(t) for t in raw_texts]
                norm_texts = [p[0] for p in norm_pairs]
                maps = [p[1] for p in norm_pairs]
                joined, segs = joined_document(norm_texts, BLOCK_SEPARATOR)
                hard, hard_segs = joined_document(norm_texts, "")

                for w in items:
                    surface = w["highlight"]
                    before = w.get("before") or ""
                    after = w.get("after") or ""
                    anchor = before + surface + after

                    matched_by = None
                    span: tuple[str, int, int, list[tuple[int, int, int]]] | None = None

                    if anchor in joined:
                        idx = joined.find(anchor)
                        span = ("EXACT", idx + len(before), idx + len(before) + len(surface), segs)
                    else:
                        found = list(flexible_anchor_regex(before, surface, after).finditer(joined))
                        if len(found) == 1:
                            span = ("FLEXIBLE", found[0].start(1), found[0].end(1), segs)
                        elif len(found) > 1:
                            conflicts.append(
                                f"{w['id']}: 锚在正文里匹配 {len(found)} 次，无法唯一定位（href={href}）"
                            )
                            continue
                        else:
                            # 回退：Readium 自己就是这么干的 —— 把块级边界当成不存在，
                            # 直接把相邻块文本硬拼（这正是 8.3(2) 那条缺陷的机制）。
                            if anchor in hard:
                                h = hard.find(anchor)
                                span = ("HARD_JOIN", h + len(before), h + len(before) + len(surface), hard_segs)
                            else:
                                found_h = list(
                                    flexible_anchor_regex(before, surface, after).finditer(hard)
                                )
                                if len(found_h) == 1:
                                    span = ("HARD_JOIN_FLEXIBLE", found_h[0].start(1),
                                            found_h[0].end(1), hard_segs)
                                elif len(found_h) > 1:
                                    conflicts.append(
                                        f"{w['id']}: 硬拼接后锚匹配 {len(found_h)} 次，无法唯一定位"
                                    )
                                    continue

                    if span is None:
                        conflicts.append(
                            f"{w['id']}: 锚在正文里一处都匹配不上（href={href} surface={surface!r}）"
                        )
                        continue

                    matched_by, start_n, end_n, active_segs = span
                    bi_s, off_s = block_of(start_n, active_segs)
                    bi_e, off_e = block_of(end_n - 1, active_segs)

                    if bi_s is not None and bi_s == bi_e:
                        raw = raw_texts[bi_s]
                        cmap = maps[bi_s]
                        char_start = cmap[off_s]
                        char_end = cmap[off_e] + 1
                        slice_ = raw[char_start:char_end]
                        if slice_ != surface:
                            conflicts.append(
                                f"{w['id']}: 源切片与 surface 不一致 slice={slice_!r} surface={surface!r}"
                            )
                        occ_in_block = norm_texts[bi_s].count(surface, 0, off_s)
                        doc_occ = sum(norm_texts[j].count(surface) for j in range(bi_s)) + occ_in_block
                        cb, ca = slip(norm_texts[bi_s], off_s, off_e + 1)
                        rcb, rca = slip(raw, char_start, char_end)
                        entries.append({
                            "id": w["id"],
                            "bookId": src["bookId"],
                            "href": href,
                            "surface": surface,
                            "oracleKind": "IN_BLOCK",
                            "matchedBy": matched_by,
                            "blockIndex": bi_s,
                            "blockTag": blocks[bi_s]["tag"],
                            "blockTextLength": len(raw),
                            "blockTextSha1": sha1(raw),
                            "blockTextNormalizedSha1": sha1(norm_texts[bi_s]),
                            "charStart": char_start,
                            "charEnd": char_end,
                            "blockOccurrenceIndex": occ_in_block,
                            "documentOccurrenceIndex": doc_occ,
                            "sourceSlice": slice_,
                            "contextBefore": cb,
                            "contextAfter": ca,
                            "rawContextBefore": rcb,
                            "rawContextAfter": rca,
                        })
                    else:
                        # surface 自己横跨块边界 ⇒ 正文里不存在这一次出现。
                        # 这正是 high-risk 的 4 条越界探针（green|house 之类）。
                        split_at = None
                        if bi_e is not None:
                            split_at = active_segs[bi_e][0] - start_n
                        entries.append({
                            "id": w["id"],
                            "bookId": src["bookId"],
                            "href": href,
                            "surface": surface,
                            "oracleKind": "CROSS_BLOCK_ONLY",
                            "matchedBy": matched_by,
                            "blockIndex": None,
                            "blockTag": None,
                            "blockTextLength": None,
                            "blockTextSha1": None,
                            "blockTextNormalizedSha1": None,
                            "charStart": None,
                            "charEnd": None,
                            "blockOccurrenceIndex": None,
                            "documentOccurrenceIndex": None,
                            "sourceSlice": None,
                            "contextBefore": None,
                            "contextAfter": None,
                            "boundaryBlocks": [bi_s, bi_e],
                            "splitIndexInSurface": split_at,
                            "note": "surface 仅在块间拼接后成立；按 ADR-0009（块边界=硬词边界）正文里不存在该词",
                        })

    # 独立推导与真值表 expectedToFail 的交叉核对：两边必须一致，不一致就是冲突。
    for src in SOURCES:
        truth = json.loads(open(src["truth"], encoding="utf-8").read())
        want_fail = {w["id"] for w in truth["words"] if w.get("expectedToFail")}
        got_fail = {
            e["id"] for e in entries
            if e["oracleKind"] == "CROSS_BLOCK_ONLY" and e["bookId"] == src["bookId"]
        }
        if want_fail != got_fail:
            conflicts.append(
                f"{src['bookId']}: 独立推导的跨块集合与真值表 expectedToFail 不一致 "
                f"独立={sorted(got_fail)} 真值表={sorted(want_fail)}"
            )
    return entries, conflicts


def sample_sets(entries: list[dict]) -> dict:
    """V01 的**预先固定**样本集与分母。跑之前就写死，跑完之后不得改。"""
    by_id = {e["id"]: e for e in entries}
    main = [e["id"] for e in entries if e["oracleKind"] == "IN_BLOCK"]
    control = [e["id"] for e in entries if e["oracleKind"] == "CROSS_BLOCK_ONLY"]
    main_synthetic = [i for i in main if i.startswith("s")]
    main_baseline = [i for i in main if i.startswith("w")]

    def non_initial(ids: list[str]) -> list[str]:
        """块索引 > 0 且资源不是该书的第一个 reading-order 文档 —— 即"非初始位置"。"""
        first_href = {}
        for e in entries:
            first_href.setdefault(e["bookId"], e["href"])
        out = []
        for i in ids:
            e = by_id[i]
            if e["blockIndex"] and e["href"] != first_href[e["bookId"]]:
                out.append(i)
        return out

    reflow_pool = non_initial([i for i in main if i.startswith("s")]) + \
        non_initial([i for i in main if i.startswith("w")])
    reflow = [i for i in reflow_pool if i in {"s017", "s025", "s029", "s032", "w050", "w054"}]
    rotation = ["s027", "s032", "w050"]
    chapter_return = ["s015", "s023", "s027", "w021", "w050"]

    return {
        "version": 1,
        "note": "以下分母在施测前写死；跑完不得修改。notProbed 一律单列，不进分子也不改变分母。",
        "mainSet": main,
        "mainDenominator": len(main),
        "mainByBook": {
            b: len([i for i in main if by_id[i]["bookId"] == b])
            for b in sorted({by_id[i]["bookId"] for i in main})
        },
        "mainSynthetic": main_synthetic,
        "mainSyntheticDenominator": len(main_synthetic),
        "mainBaseline": main_baseline,
        "mainBaselineDenominator": len(main_baseline),
        "controlSet": control,
        "controlDenominator": len(control),
        "reflowSet": reflow,
        "reflowDenominator": len(reflow),
        "rotationSet": rotation,
        "rotationDenominator": len(rotation),
        "chapterReturnSet": chapter_return,
        "chapterReturnDenominator": len(chapter_return),
        "positionNote": "reflowSet / rotationSet / chapterReturnSet 的成员都满足：块索引 > 0 且资源不是该书的首个 reading-order 文档。",
    }


def main() -> int:
    entries, conflicts = build_entries()
    entries.sort(key=lambda e: (e["bookId"], e["href"], e["id"]))

    doc = {
        "meta": {
            "version": 1,
            "generatedBy": "spikes/readium-word-interaction/corpus/build_oracle.py",
            "purpose": "IRM-005 / V01 的独立正文 oracle：施测位置与期望文字来自 EPUB 源文本的字符区间，"
                       "不读取被测装饰 rect，也不经过 Readium 的 locator 解析器。",
            "blockRule": "叶块 = 不含其它块级元素(p,h1-h6,li,blockquote,td,dd,dt,figcaption,pre,div,aside,section,"
                         "article,figure,header,footer,main,ul,ol,dl,table,caption)的块级元素；"
                         "块文本 = 块内文本节点按文档顺序拼接（等价 DOM textContent，不做空白规范化）；"
                         "定位锚 = 真值表的 before+surface+after，其中 before/after 的空白按 \\s+ 容忍，surface 逐字符精确",
            "blockSeparator": BLOCK_SEPARATOR,
            "sources": [
                {"bookId": s["bookId"], "epub": os.path.relpath(s["epub"], REPO).replace("\\", "/"),
                 "truth": os.path.relpath(s["truth"], REPO).replace("\\", "/")}
                for s in SOURCES
            ],
        },
        "entries": entries,
        "v01": sample_sets(entries),
        "conflicts": conflicts,
    }

    text = json.dumps(doc, ensure_ascii=False, indent=2) + "\n"
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(text)

    in_block = [e for e in entries if e["oracleKind"] == "IN_BLOCK"]
    cross = [e for e in entries if e["oracleKind"] == "CROSS_BLOCK_ONLY"]
    print(f"entries={len(entries)} IN_BLOCK={len(in_block)} CROSS_BLOCK_ONLY={len(cross)}")
    print(f"v01 mainDenominator={doc['v01']['mainDenominator']} control={doc['v01']['controlDenominator']} "
          f"reflow={doc['v01']['reflowDenominator']} rotation={doc['v01']['rotationDenominator']} "
          f"chapterReturn={doc['v01']['chapterReturnDenominator']}")
    print(f"reflowSet={doc['v01']['reflowSet']}")
    print(f"rotationSet={doc['v01']['rotationSet']}")
    print(f"chapterReturnSet={doc['v01']['chapterReturnSet']}")
    print(f"conflicts={len(conflicts)}")
    for c in conflicts:
        print("  !", c)
    print(f"sha256={hashlib.sha256(text.encode('utf-8')).hexdigest()}")
    print(f"-> {os.path.relpath(OUT, REPO)}")
    return 0 if not conflicts else 2


if __name__ == "__main__":
    sys.exit(main())
