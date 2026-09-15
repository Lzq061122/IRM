#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
IRM-012 vocabulary import fixtures generator + expectation oracle (QA exclusive zone).

This script is QA-owned. It does TWO things:

1. Materialises the small CSV/TSV edge fixtures under test-fixtures/vocabulary/.
   Binary-sensitive fixtures (BOM / CRLF / illegal UTF-8) are written as exact bytes
   so the import behaviour is reproducible and auditable.

2. Computes the HUMAN expectation for every fixture using a reference parser that
   encodes the QA rulings documented in docs/qa/IRM-012/testplan.md and
   contract-checklist.md. It is derived ONLY from the spec (IRM Implementation
   Specification v0.1.md, §U IRM-012) and the frozen domain contract
   (core/domain/.../model/{Vocabulary,Results}.kt, app/.../db/IrmEntities.kt,
   IrmDaos.kt). It does NOT read any implementation output -- there is no
   implementation yet (DEV is parallel). This avoids the "self-fulfilling prophecy"
   trap from lessons-log 2026-09-12.

Rulings encoded here (see testplan.md §裁定 for full rationale / 出处):
- lineNumber        = 1-based PHYSICAL source line (header is line 1; BOM is the
                      first 3 bytes of line 1, not a separate line).
- totalLines        = 1 header + N logical data rows (a quoted embedded newline is
                      ONE logical row, so totalLines may differ from physical lines).
- normalization      = NFC then Locale.ROOT lowercase  (== frozen Lemma.of).
- field trim         = each field trimmed of leading/trailing whitespace, incl. lemma.
- empty physical line (0 fields)            -> skipped (not counted, not rejected).
- line with fields but empty lemma          -> RejectedRow(MISSING_LEMMA).
- columns > header columns                  -> RejectedRow(EXTRA_COLUMNS).
- columns < header columns (optional miss) -> OK, missing optionals = null.
- illegal UTF-8 bytes                       -> encodingOk=false; offending line
                      -> RejectedRow(ENCODING); not counted as valid.
- duplicateCount    = rows whose (language,normalizedLemma,entryType) key was already
                      seen in THIS import.
- preview.validCount     = candidate-valid rows (non-empty lemma, pre-dedup).
- summary.validCount    = distinct entries actually imported (candidateValid - duplicateCount).
- sourceHash        = SHA-256 of the fixture's raw bytes (idempotency key).

Run:  python3 test-fixtures/vocabulary/make_vocab_fixtures.py
Writes: the .csv/.tsv files + expectations.json + fixtures.sha256 (sidecar).
"""

import hashlib
import json
import os
import re
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))

# ---- reference parser (mirrors QA rulings, NOT any implementation) -----------

REASON_MISSING = "MISSING_LEMMA"
REASON_EXTRA = "EXTRA_COLUMNS"
REASON_ENCODING = "ENCODING"

LANG = "en"
ETYPE = "SINGLE_WORD"


def norm(lemma: str) -> str:
    """Frozen Lemma.of: NFC then Locale.ROOT lowercase."""
    return unicodedata.normalize("NFC", lemma).lower()


def sniff_delimiter(header_fields):
    """Mirror DEV auto-sniff: choose tab if header has more tab-separated cols."""
    joined = "\t".join(header_fields)
    # crude: count delimiters present in the raw header handled by caller; here we
    # simply decide based on which delimiter yields >=2 fields for the header.
    return "\t" if header_fields.count("\t") >= 1 and len(header_fields.split("\t")) >= 2 else ","


def parse_logical_rows(physical_lines, start_idx, delim):
    """Yield (start_phys_line, [fields]) logical rows from physical_lines[start_idx:].

    RFC4180-ish: double-quote quoting, '' => escaped quote, quoted field may span
    physical lines (embedded newline preserved as \\n inside the field).
    """
    idx = start_idx
    n = len(physical_lines)
    while idx < n:
        fields = []
        cur = ""
        in_quotes = False
        start_phys = idx + 1  # 1-based physical line of row start
        line = physical_lines[idx]
        j = 0
        ended = False
        while j < len(line):
            c = line[j]
            if in_quotes:
                if c == '"':
                    if j + 1 < len(line) and line[j + 1] == '"':
                        cur += '"'
                        j += 2
                        continue
                    in_quotes = False
                    j += 1
                    continue
                cur += c
                j += 1
                continue
            if c == '"':
                in_quotes = True
                j += 1
                continue
            if c == delim:
                fields.append(cur)
                cur = ""
                j += 1
                continue
            cur += c
            j += 1
        # end of this physical line
        if in_quotes:
            cur += "\n"  # embedded newline continues the field
            idx += 1
            continue
        fields.append(cur)
        ended = True
        idx += 1
        yield (start_phys, fields)
        # (loop continues; `ended` unused but documents row boundary)
        break_outer = False
        # the while above already advanced; we just need to continue outer loop
        # NOTE: we already yielded and broke inner via idx+=1; restart cleanly
        _ = ended
        if break_outer:
            break
    # If we exited because inner while ended without yielding (shouldn't happen
    # because we yield then break), nothing more.


def parse_all(raw: bytes, detected_delim: str = None):
    """Return dict of oracle expectations for one fixture's raw bytes."""
    out = {
        "encodingOk": True,
        "hasBom": False,
        "headerOk": True,
        "rejected": [],
        "duplicateCount": 0,
        "validCount": 0,        # candidate-valid rows (pre-dedup)
        "distinctValid": 0,     # post-dedup distinct entries
        "totalLines": 0,
    }
    has_bom = raw.startswith(b"\xef\xbb\xbf")
    out["hasBom"] = has_bom
    body = raw[3:] if has_bom else raw
    # decode
    try:
        text = body.decode("utf-8")
    except UnicodeDecodeError:
        out["encodingOk"] = False
        text = body.decode("utf-8", errors="replace")
    # split physical lines, drop a single trailing empty produced by final newline
    physical = text.split("\n")
    if physical and physical[-1] == "":
        physical.pop()
    if not physical:
        out["headerOk"] = False
        out["totalLines"] = 0
        return out
    # parse header (line 1) to locate columns by NAME
    header_fields = next(parse_logical_rows(physical, 0, ","))[1]
    delim = detected_delim
    if delim is None:
        # auto-sniff: prefer tab if header splits into >=2 on tab, else comma
        if len("\t".join(header_fields).split("\t")) >= 2 and "," not in "\t".join(header_fields):
            delim = "\t"
        else:
            delim = ","
    # locate lemma column (case-insensitive header match)
    lower = [h.strip().lower() for h in header_fields]
    if "lemma" not in lower:
        out["headerOk"] = False
        out["totalLines"] = len(physical)
        return out
    lemma_idx = lower.index("lemma")
    ncols_header = len(header_fields)
    # parse data rows
    seen_keys = set()
    candidate_valid = 0
    data_rows = list(parse_logical_rows(physical, 1, delim))
    out["totalLines"] = 1 + len(data_rows)
    for start_phys, fields in data_rows:
        # encoding: if any field contains U+FFFD replacement char -> ENCODING reject
        if any("\ufffd" in f for f in fields):
            out["rejected"].append({
                "lineNumber": start_phys,
                "raw": _raw_of(physical, start_phys),
                "reason": REASON_ENCODING,
            })
            continue
        # column count anomaly
        if len(fields) > ncols_header:
            out["rejected"].append({
                "lineNumber": start_phys,
                "raw": _raw_of(physical, start_phys),
                "reason": REASON_EXTRA,
            })
            continue
        # trim all fields
        fields = [f.strip() for f in fields]
        lemma = fields[lemma_idx] if lemma_idx < len(fields) else ""
        if lemma == "":
            out["rejected"].append({
                "lineNumber": start_phys,
                "raw": _raw_of(physical, start_phys),
                "reason": REASON_MISSING,
            })
            continue
        candidate_valid += 1
        key = (LANG, norm(lemma), ETYPE)
        if key in seen_keys:
            out["duplicateCount"] += 1
        else:
            seen_keys.add(key)
            out["distinctValid"] += 1
    out["validCount"] = candidate_valid
    return out


def _raw_of(physical, start_phys):
    """Best-effort raw line for the rejected row (physical line text)."""
    idx = start_phys - 1
    if 0 <= idx < len(physical):
        return physical[idx]
    return ""


# ---- fixture definitions (exact bytes) --------------------------------------

def CRLF(s: str) -> bytes:
    return s.replace("\n", "\r\n").encode("utf-8")


FIXTURES = []


def add(name, raw: bytes, detected_delim=None, note=""):
    FIXTURES.append((name, raw, detected_delim, note))


# F1 basic CSV (case #1)
add("basic.csv",
    "lemma,gloss_zh,pos,rank\napple,苹果,noun,1\nbanana,香蕉,noun,2\ncherry,樱桃,noun,3\n".encode("utf-8"),
    note="正常 CSV：lemma 必填，可选 gloss_zh/pos/rank")

# F2 TSV (case #2) detectedDelimiter=null -> auto-sniff
add("tsv.tsv",
    "lemma\tgloss_zh\tpos\trank\ndog\t狗,noun\t1\ncat\t猫\tnoun\t2\nox\t牛,家畜\tnoun\t4\n".encode("utf-8"),
    detected_delim=None,
    note="TSV 制表符；detectedDelimiter 为空须嗅探；gloss '牛,家畜' 含逗号但非分隔符")

# F3 BOM (case #3)
add("bom.csv",
    b"\xef\xbb\xbf" + "lemma,gloss_zh\napple,苹果\nbanana,香蕉\n".encode("utf-8"),
    note="UTF-8 BOM：hasBom=true，首行列名不被污染")

# F4 illegal UTF-8 (case #4)
add("illegal_utf8.csv",
    "lemma,gloss_zh\napple,苹果\nbad,\xff\xfe\n".encode("utf-8"),
    note="非法 UTF-8 字节 0xFF 0xFE：encodingOk=false，该行 ENCODING 拒绝")

# F5 missing lemma (case #5)
add("missing_lemma.csv",
    "lemma,gloss_zh\napple,苹果\n,空词义\nbanana,香蕉\n".encode("utf-8"),
    note="缺 lemma 行 -> RejectedRow，物理行号与源文件一致")

# F5b BOM + missing lemma (offset check)
add("bom_missing_lemma.csv",
    b"\xef\xbb\xbf" + "lemma,gloss_zh\n,nohead\napple,苹果\n".encode("utf-8"),
    note="BOM 占第1行(表头)，缺 lemma 落在物理第2行")

# F6 line endings (case #6): CRLF + empty line + pure-delimiter line + no trailing newline
add("line_endings.csv",
    CRLF("lemma,gloss_zh\napple,苹果\n\n,,,\nbanana,香蕉"),
    note="CRLF；空行(第3行)跳过；纯分隔符行(第4行 ', ,') -> MISSING_LEMMA；末行无换行")

# F7 quoted fields (case #7)
add("quoted.csv",
    ("lemma,gloss_zh,pos,rank\n"
     '"hello, world",你好世界,phrase,1\n'
     '"multi\nline",多行,noun,2\n'
     '"say ""hi""",说"嗨",verb,3\n'
     "  spaced  ,带空格,noun,4\n").encode("utf-8"),
    note="引号字段：含逗号/含换行/\"\"转义/首尾空格trim")

# F8 duplicates + case variants (case #9)
add("duplicates.csv",
    "lemma,gloss_zh\nApple,苹果\napple,苹果2\nAPPLE,苹果3\nbanana,香蕉\nbanana,香蕉2\n".encode("utf-8"),
    note="表内重复+大小写变体：Apple/apple/APPLE->apple；banana x2")

# F8b apostrophe variants (case #9) -- SPEC vs FROZEN CONTRACT CONFLICT
add("duplicates_apostrophe.csv",
    "lemma,gloss_zh\nchildren's,孩子\nchildrens,孩子们\ndon't,不要\ndont,别\n".encode("utf-8"),
    note="撇号变体：规格要求合并，冻结 Lemma.of 不折叠撇号 -> 待仲裁")

# F9 idempotency source == basic.csv (case #10): re-use basic.csv bytes
add("idempotent.csv",
    "lemma,gloss_zh,pos,rank\napple,苹果,noun,1\nbanana,香蕉,noun,2\ncherry,樱桃,noun,3\n".encode("utf-8"),
    note="与 basic.csv 字节相同 -> 同 sourceHash，重复导入幂等")

# F9b modified re-import (case #11)
add("rev2_modified.csv",
    "lemma,gloss_zh,pos,rank\napple,苹果,noun,1\nbanana,香蕉,noun,2\ndate,枣,noun,3\n".encode("utf-8"),
    note="修改后再导入（cherry->date）：新 sourceHash -> 新 revision，旧 revision 保留")

# F10 extra columns (case #8)
add("extra_columns.csv",
    "lemma,gloss_zh\napple,苹果,名词,1\nbanana,香蕉\n".encode("utf-8"),
    note="多列(第2行4字段) -> EXTRA_COLUMNS；少列(第3行)可选列补 null 合法")

# F11 few columns (case #8)
add("few_columns.csv",
    "lemma,gloss_zh,pos,rank\napple\nbanana,香蕉\n".encode("utf-8"),
    note="少列：仅 lemma 或 lemma+gloss，可选列缺失 -> 合法(null)")

# F12 two lists sharing entries (case #13 delete cascade)
add("list_a.csv",
    "lemma\napple\nbanana\ncherry\n".encode("utf-8"),
    note="词表A：apple/banana/cherry")
add("list_b.csv",
    "lemma\napple\nbanana\ndate\n".encode("utf-8"),
    note="词表B：apple/banana/date（与A共享 apple/banana）")


def main():
    results = {}
    sha_sidecar = []
    for name, raw, delim, note in FIXTURES:
        path = os.path.join(HERE, name)
        with open(path, "wb") as f:
            f.write(raw)
        sha = hashlib.sha256(raw).hexdigest()
        exp = parse_all(raw, detected_delim=delim)
        exp["sourceHash"] = sha
        exp["note"] = note
        exp["detectedDelimiter"] = delim
        results[name] = exp
        sha_sidecar.append(f"{sha}  {name}")
    # big list expectation (generated on demand by make_big_list.py; not materialised)
    results["big_list.csv"] = {
        "note": "超大表：由 make_big_list.py 生成 10000 行（word00001..word10000，全去重）。不落盘以避免仓库膨胀。",
        "generatedBy": "make_big_list.py",
        "encodingOk": True,
        "hasBom": False,
        "headerOk": True,
        "totalLines": 10001,
        "validCount": 10000,
        "distinctValid": 10000,
        "duplicateCount": 0,
        "rejected": [],
        "sourceHash": "see make_big_list.py output",
        "detectedDelimiter": None,
    }
    with open(os.path.join(HERE, "expectations.json"), "w", encoding="utf-8") as f:
        json.dump(results, f, ensure_ascii=False, indent=2)
    with open(os.path.join(HERE, "fixtures.sha256"), "w", encoding="utf-8") as f:
        f.write("\n".join(sha_sidecar) + "\n")
    print("wrote", len(FIXTURES), "fixtures + expectations.json + fixtures.sha256")
    for name, _, _, _ in FIXTURES:
        e = results[name]
        print(f"  {name}: totalLines={e['totalLines']} valid={e['validCount']} "
              f"distinct={e['distinctValid']} dup={e['duplicateCount']} "
              f"rejected={len(e['rejected'])} bom={e['hasBom']} enc={e['encodingOk']}")


if __name__ == "__main__":
    main()
