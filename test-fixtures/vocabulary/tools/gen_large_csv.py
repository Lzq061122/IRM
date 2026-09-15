#!/usr/bin/env python3
"""生成超上限大表（用作 QA-015 的输入）。

用法： python tools/gen_large_csv.py <rows> <out.csv>
默认 20001 行数据行（= 建议上限 20000 + 1），用于验证"超限必须明确拒绝，不能 OOM/静默截断"。
"""
import sys

rows = int(sys.argv[1]) if len(sys.argv) > 1 else 20001
out = sys.argv[2] if len(sys.argv) > 2 else "large.csv"
with open(out, "w", encoding="utf-8", newline="") as f:
    f.write("lemma,gloss_zh,pos,rank\n")
    for i in range(rows):
        f.write(f"genword{i},生成词{i},n.,{i}\n")
print(f"wrote {rows} data rows -> {out}")
