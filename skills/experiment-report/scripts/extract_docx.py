#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""按顺序提取 DOCX 的段落、表格、图注与图片信息。

用法:
    python scripts/extract_docx.py <file.docx>
"""
import sys
from pathlib import Path
from docx import Document
from docx.oxml.ns import qn


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    if len(sys.argv) != 2:
        print("用法: python scripts/extract_docx.py <file.docx>")
        return 2
    path = Path(sys.argv[1])
    if not path.exists():
        print(f"错误: 文件不存在: {path}")
        return 2
    doc = Document(str(path))
    body = doc.element.body
    print(f"文件: {path}")
    print(f"段落: {len(doc.paragraphs)}，表格: {len(doc.tables)}，图片: {len(doc.inline_shapes)}")
    for i, el in enumerate(body):
        tag = el.tag.split("}")[-1]
        if tag == "p":
            text = "".join(t.text or "" for t in el.findall(".//" + qn("w:t"))).strip().replace("\n", " ")
            pstyle = ""
            pb = ""
            p = None
            # find paragraph wrapper without relying on private API
            for cand in doc.paragraphs:
                if cand._p is el:
                    pstyle = cand.style.name
                    pb = " pageBreakBefore" if cand.paragraph_format.page_break_before else ""
                    break
            if text or pstyle:
                print(f"P{i} [{pstyle}{pb}] {text}")
        elif tag == "tbl":
            rows = el.findall(".//" + qn("w:tr"))
            print(f"T{i} 表格行数={len(rows)}")
        elif tag == "sectPr":
            print(f"S{i} sectPr")
    print("\n图片列表:")
    for i, shape in enumerate(doc.inline_shapes):
        print(f"  img{i}: width={round(shape.width.cm, 1)}cm height={round(shape.height.cm, 1)}cm")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
