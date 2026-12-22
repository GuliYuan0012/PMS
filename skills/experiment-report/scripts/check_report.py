#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""实验报告结构与格式检查器。

用法:
    python scripts/check_report.py <report.docx>

检查项:
- 必需章节、教师区
- 图表编号连续性
- 截图占位与图注
- 示例项目内容/敏感信息
- 图片数量、表格数量

没有错误返回 0；有错误返回 1。
"""
import re
import sys
from pathlib import Path

from docx import Document


def norm(text):
    return re.sub(r"\s+", " ", (text or "").strip())


def all_text(doc):
    parts = [p.text for p in doc.paragraphs]
    for table in doc.tables:
        for row in table.rows:
            for cell in row.cells:
                parts.append(cell.text)
    return "\n".join(parts)


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    if len(sys.argv) != 2:
        print("用法: python scripts/check_report.py <report.docx>")
        return 2
    path = Path(sys.argv[1])
    if not path.exists():
        print(f"错误: 文件不存在: {path}")
        return 2
    doc = Document(str(path))
    text = all_text(doc)
    errors = []
    warnings = []

    # 1. required chapters
    for heading in ["一、实验目的", "二、知识点", "三、实验内容", "四、实验结果与分析"]:
        if heading not in text:
            errors.append(f"缺少章节：{heading}")

    # 2. teacher area
    for label in ["教师评语", "成绩评定", "任课教师签名"]:
        if label not in text:
            errors.append(f"缺少模板教师区：{label}")

    # 3. cover fields
    cover_fields = ["课程名称", "考核方式", "考查题目", "姓  名", "学  号", "年  级", "专业班级"]
    for label in cover_fields:
        if label not in text:
            warnings.append(f"封面字段未找到：{label}")

    # 4. caption numbering
    figures = []
    tables = []
    for p in doc.paragraphs:
        t = norm(p.text)
        m = re.match(r"^图\s*(\d+)\s+.+", t)
        if m:
            figures.append((int(m.group(1)), t))
        m = re.match(r"^表\s*(\d+)\s+.+", t)
        if m:
            tables.append((int(m.group(1)), t))
    for kind, items in [("图", figures), ("表", tables)]:
        if not items:
            warnings.append(f"未找到{kind}注（图 1 ... / 表 1 ...）")
            continue
        nums = [n for n, _ in items]
        expected = list(range(1, max(nums) + 1))
        if nums != expected:
            errors.append(f"{kind}号不连续或顺序错误：{nums}，应为 {expected}")
        elif len(nums) != len(set(nums)):
            errors.append(f"{kind}号重复：{nums}")

    # 5. screenshot placeholders
    placeholders = re.findall(r"【截图占位\s*\d*】", text)
    if not placeholders:
        warnings.append("未找到截图占位（若用户要求本人插入截图，应预留【截图占位】）")
    else:
        # Check every placeholder has figure caption after it in document order (tables included)
        seq = []
        for p in doc.paragraphs:
            t = norm(p.text)
            if "【截图占位" in t:
                seq.append(("placeholder", p))
            elif re.match(r"^图\s*\d+\s+.+", t):
                seq.append(("caption", p))
        open_placeholder = 0
        for kind, p in seq:
            if kind == "placeholder":
                open_placeholder += 1
            elif open_placeholder:
                open_placeholder -= 1
        if open_placeholder:
            warnings.append(f"有 {open_placeholder} 个截图占位没有紧随其后的图注，请检查图文对应")

    # 6. contamination from sample project
    banned = [
        "校园二手交易平台", "campus-market", "campusmarket", "gitee.com/zhangsan2024",
        "闲置商品", "商品发布", "交易订单", "zhangsan2024",
    ]
    for word in banned:
        if word in text:
            errors.append(f"疑似混入示例项目内容：{word}")

    # 6.5 screenshot meta instructions in body/captions
    for pat in [r"由本人截取", r"由本人插入", r"截取后插入", r"后插入"]:
        if re.search(pat, text):
            errors.append(f"正文/图注出现截图元说明（请删除）：{pat}")

    # 7. sensitive patterns
    sensitive_patterns = [
        r"DB_PASSWORD\s*[=:：]", r"DB_ROOT_PASSWORD\s*[=:：]",
        r"JWT_SECRET\s*[=:：]", r"APP_CONFIG_SECRET\s*[=:：]",
        r"ENC:[A-Za-z0-9+/=:-]{8,}", r"Test@1234",
    ]
    for pat in sensitive_patterns:
        if re.search(pat, text):
            errors.append(f"疑似包含敏感信息（模式 {pat}），请删除或改为占位说明")

    # 8. evidence/status sanity
    for word in ["测试通过", "实测通过", "验证通过"]:
        if word in text:
            # 仅在测试表/结论语境中提示；不阻断（可能在描述历史资料）
            warnings.append(f"出现“{word}”，请确认有本人实测证据，否则改为待验证")
    if "待本人实测" not in text and "待验证" not in text:
        warnings.append("未发现“待本人实测/待验证”标记，请确认没有把未实测测试写成通过")

    # 9. counts
    print(f"文件: {path}")
    print(f"段落: {len(doc.paragraphs)}，表格: {len(doc.tables)}，图片: {len(doc.inline_shapes)}")
    print(f"图注: {len(figures)}，表注: {len(tables)}，截图占位: {len(placeholders)}")
    print("图注列表:")
    for n, t in figures:
        print(f"  {t}")
    print("表注列表:")
    for n, t in tables:
        print(f"  {t}")
    if errors:
        print("\n错误:")
        for e in errors:
            print("  -", e)
    if warnings:
        print("\n警告:")
        for w in warnings:
            print("  -", w)
    if not errors and not warnings:
        print("\n检查通过（无错误/警告）")
    elif not errors:
        print("\n结构检查通过，但有警告。")
    else:
        print("\n检查未通过。")
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
