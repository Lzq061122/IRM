#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
IRM-004 NLP golden 生成器（仅用 Python 标准库）。

产出 test-fixtures/nlp/*.json，为 IRM-010（分词/断句）与 IRM-011（词形还原）
提供标注基准。覆盖边缘情况：
  - 直撇号 ' 与弯撇号 '（混用）
  - 连字符：行末断词（U+00AD 软连字符）与复合词
  - 缩写 / contractions（don't、it's、children's）
  - 所有格（children's、James'）
  - 句末缩写（Mr.、e.g.）避免错误断句
  - Unicode（非 ASCII 空格 U+00A0、重音字母）
  - 超长句（触发 fallback）

偏移由脚本自动计算，避免手写错误。脚本用 SHY 感知匹配计算 token 在原文中的
[start, end)：原文里的软连字符 U+00AD 会被跳过，使 span 覆盖断词位置。
Kotlin 一致性测试会以相同规则校验（text.substring(start,end) 去掉 U+00AD 后
等于 surface）。

完成后本脚本会把每个 golden 文件以 category="nlp-golden" 合并进 MANIFEST.json。
"""

import hashlib
import json
import os

SHY = "\u00ad"  # 软连字符：行末断词标记


def find_span(text, cursor, surface):
    """在 text[cursor:] 中找最早一段，去掉 U+00AD 后等于 surface 的 [start,end)。

    text 与 surface 中的 U+00AD（软连字符）都会在比较时被跳过，使断词位置能被覆盖。
    """
    n = len(surface)
    L = len(text)
    i = cursor
    while i < L:
        j = 0
        k = i
        while k < L and j < n:
            ct = text[k]
            if ct == SHY:
                k += 1
                continue
            cs = surface[j]
            if cs == SHY:
                j += 1
                continue
            if ct == cs:
                j += 1
                k += 1
            else:
                break
        if j == n:
            e = k
            while e > i and text[e - 1] == SHY:
                e -= 1
            return i, e
        i += 1
    raise ValueError("无法在原文中定位 token=%r（from %d）" % (surface, cursor))


def build_tokens(text, token_defs):
    """token_defs: [(surface, lemma, pos), ...]；返回带 start/end 的 token 列表。"""
    out = []
    cursor = 0
    for surface, lemma, pos in token_defs:
        s, e = find_span(text, cursor, surface)
        out.append({
            "surface": surface,
            "start": s,
            "end": e,
            "lemma": lemma,
            "pos": pos,
        })
        cursor = e
        # 跳过分隔空格
        if cursor < len(text) and text[cursor] == " ":
            cursor += 1
    return out


def build_sentences(text, sentences):
    """根据句子文本在原文中定位 [start,end)。"""
    out = []
    cursor = 0
    for sent in sentences:
        s, e = find_span(text, cursor, sent)
        out.append({"text": sent, "start": s, "end": e})
        cursor = e
        if cursor < len(text) and text[cursor] == " ":
            cursor += 1
    return out


def emit(case, nlp_dir):
    text = case["text"]
    sent_objs = build_sentences(text, case["sentences"])
    tok_objs = build_tokens(text, case["tokens"])
    # 自洽校验：去 SHY 后 token 拼接 == 去 SHY 后原文
    stripped = text.replace(SHY, "")
    recon = " ".join(t["surface"].replace(SHY, "") for t in tok_objs)
    assert recon == stripped, (
        "token 拼接与原文不一致: %r vs %r" % (recon, stripped))
    sent_recon = " ".join(s["text"].replace(SHY, "") for s in sent_objs)
    assert sent_recon == stripped, "句子拼接与原文不一致"
    doc = {
        "id": case["id"],
        "description": case["description"],
        "text": text,
        "sentences": sent_objs,
        "tokens": tok_objs,
    }
    path = os.path.join(nlp_dir, case["id"] + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(doc, f, ensure_ascii=False, indent=2)
    return path


def sha256_of(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


# ----------------------------------------------------------------------------
# 各 golden case（全部原创英文，无版权内容）
# ----------------------------------------------------------------------------

CASES = [
    {
        "id": "apostrophes",
        "description": "直撇号 ' 与弯撇号 ' 混用；覆盖 contraction（it's、don't）"
                       "与所有格（children's、James'）。",
        "text": "It's a quiet morning. The children's books don't belong here. "
                "James' hat is old.",
        "sentences": [
            "It's a quiet morning.",
            "The children's books don't belong here.",
            "James' hat is old.",
        ],
        "tokens": [
            ("It's", "it is", "PRON_VERB"),
            ("a", "a", "DET"),
            ("quiet", "quiet", "ADJ"),
            ("morning.", "morning", "NOUN"),
            ("The", "the", "DET"),
            ("children's", "child", "NOUN_POS"),
            ("books", "book", "NOUN"),
            ("don't", "do not", "VERB_NEG"),
            ("belong", "belong", "VERB"),
            ("here.", "here", "ADV"),
            ("James'", "James", "PROPN_POS"),
            ("hat", "hat", "NOUN"),
            ("is", "be", "AUX"),
            ("old.", "old", "ADJ"),
        ],
    },
    {
        "id": "hyphens",
        "description": "连字符两类：行末断词（re­ported，U+00AD 软连字符应被去掉，"
                       "还原为 reported）与复合词（well-known 作为一个 token）。",
        "text": "The captain re\u00adported the well-known signal.",
        "sentences": [
            "The captain re\u00adported the well-known signal.",
        ],
        "tokens": [
            ("The", "the", "DET"),
            ("captain", "captain", "NOUN"),
            ("reported", "report", "VERB"),
            ("the", "the", "DET"),
            ("well-known", "well-known", "ADJ"),
            ("signal.", "signal", "NOUN"),
        ],
    },
    {
        "id": "abbreviations",
        "description": "句末缩写 Mr.、e.g. 不应触发错误断句；整段应为 3 句。",
        "text": "Mr. Smith went home. He was e.g. tired. We left.",
        "sentences": [
            "Mr. Smith went home.",
            "He was e.g. tired.",
            "We left.",
        ],
        "tokens": [
            ("Mr.", "Mr", "NOUN_ABBR"),
            ("Smith", "Smith", "PROPN"),
            ("went", "go", "VERB"),
            ("home.", "home", "ADV"),
            ("He", "he", "PRON"),
            ("was", "be", "AUX"),
            ("e.g.", "e.g.", "ADV_ABBR"),
            ("tired.", "tired", "ADJ"),
            ("We", "we", "PRON"),
            ("left.", "leave", "VERB"),
        ],
    },
    {
        "id": "unicode",
        "description": "Unicode：非 ASCII 空格（U+00A0 不换行空格）与重音字母"
                       "（café、naïve、résumé）。token 偏移需精确包含 NBSP。",
        "text": "The caf\u00e9 serves na\u00efve r\u00e9sum\u00e9 clients. "
                "We counted 100\u00a0birds.",
        "sentences": [
            "The caf\u00e9 serves na\u00efve r\u00e9sum\u00e9 clients.",
            "We counted 100\u00a0birds.",
        ],
        "tokens": [
            ("The", "the", "DET"),
            ("caf\u00e9", "caf\u00e9", "NOUN"),
            ("serves", "serve", "VERB"),
            ("na\u00efve", "na\u00efve", "ADJ"),
            ("r\u00e9sum\u00e9", "r\u00e9sum\u00e9", "NOUN"),
            ("clients.", "client", "NOUN"),
            ("We", "we", "PRON"),
            ("counted", "count", "VERB"),
            ("100\u00a0birds.", "100 birds", "NUM_NOUN"),
        ],
    },
    {
        "id": "long_sentence",
        "description": "超长单句（仅末尾一个句号），用于触发分词/断句的 fallback 路径；"
                       "期望整段解析为 1 个句子。lemma 仅作近似（小写），"
                       "本 fixture 重点在句子边界。",
        "text": (
            "Although the small museum closed its doors for the winter the curator "
            "still walked the empty halls each morning and although the visitors had "
            "gone she recorded the temperature of every room and although the letters "
            "had stopped arriving she answered each one in her head and although the "
            "clock on the stair had fallen silent she wound it anyway and although the "
            "garden beyond the window turned to frost she kept the lamp beside the desk "
            "burning and although the town forgot the little building she remembered "
            "every face that had ever paused before the glass."
        ),
        "sentences": [
            # 整段即一句（脚本会自动定位首尾偏移）
            "Although the small museum closed its doors for the winter the curator "
            "still walked the empty halls each morning and although the visitors had "
            "gone she recorded the temperature of every room and although the letters "
            "had stopped arriving she answered each one in her head and although the "
            "clock on the stair had fallen silent she wound it anyway and although the "
            "garden beyond the window turned to frost she kept the lamp beside the desk "
            "burning and although the town forgot the little building she remembered "
            "every face that had ever paused before the glass.",
        ],
        "tokens": None,  # 由下方按空格切分生成（近似 lemma）
    },
]


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    root = os.path.dirname(here)
    nlp_dir = os.path.join(root, "nlp")
    os.makedirs(nlp_dir, exist_ok=True)

    # long_sentence 的 token 由空格切分近似生成
    for case in CASES:
        if case["tokens"] is None:
            parts = case["text"].split(" ")
            case["tokens"] = [(p, p.lower(), "WORD") for p in parts]

    written = []
    for case in CASES:
        written.append(emit(case, nlp_dir))

    # 合并进 MANIFEST.json
    manifest_path = os.path.join(root, "MANIFEST.json")
    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = json.load(f)
    existing = {fx["path"] for fx in manifest["fixtures"]}
    for case in CASES:
        rel = "nlp/" + case["id"] + ".json"
        if rel in existing:
            continue
        manifest["fixtures"].append({
            "path": rel,
            "category": "nlp-golden",
            "expected": {"status": "ready"},
            "description": case["description"],
            "sha256": sha256_of(os.path.join(nlp_dir, case["id"] + ".json")),
        })
    with open(manifest_path, "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print("Wrote", len(written), "NLP golden files; MANIFEST.json updated")


if __name__ == "__main__":
    main()
