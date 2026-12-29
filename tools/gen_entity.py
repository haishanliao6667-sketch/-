# -*- coding: utf-8 -*-
"""从 schema.sql 生成 MyBatis-Plus 实体类。

约定：
  - 表名 t_post -> 类名 Post
  - 列名 created_at -> 字段 createdAt
  - 主键 id -> @TableId(type = IdType.AUTO)
  - created_at / updated_at -> @TableField(fill = ...)
"""
import os
import re

SQL = r"D:\dp工作区\校园集市_校园闲置交易与社区平台\03_代码\sql\schema.sql"
OUT_DIR = (r"D:\dp工作区\校园集市_校园闲置交易与社区平台\03_代码"
           r"\campus-market-server\src\main\java\com\campus\market\entity")

TYPE_MAP = [
    (re.compile(r"^BIGINT", re.I), "Long"),
    (re.compile(r"^INT", re.I), "Integer"),
    (re.compile(r"^TINYINT", re.I), "Integer"),
    (re.compile(r"^SMALLINT", re.I), "Integer"),
    (re.compile(r"^DECIMAL", re.I), "BigDecimal"),
    (re.compile(r"^DOUBLE|^FLOAT", re.I), "Double"),
    (re.compile(r"^DATETIME|^TIMESTAMP", re.I), "LocalDateTime"),
    (re.compile(r"^DATE$", re.I), "LocalDate"),
    (re.compile(r"^JSON|^TEXT|^VARCHAR|^CHAR|^LONGTEXT", re.I), "String"),
]

IMPORTS_EXTRA = {
    "BigDecimal": "java.math.BigDecimal",
    "LocalDateTime": "java.time.LocalDateTime",
    "LocalDate": "java.time.LocalDate",
}


def java_type(sql_type):
    sql_type = sql_type.strip()
    for pattern, jt in TYPE_MAP:
        if pattern.search(sql_type):
            return jt
    return "String"


def camel(name):
    parts = name.lower().split("_")
    return parts[0] + "".join(p.capitalize() for p in parts[1:])


def pascal(name):
    return "".join(p.capitalize() for p in name.split("_"))


def parse(sql_text):
    tables = []
    for m in re.finditer(r"CREATE TABLE (\w+) \((.*?)\n\) ENGINE", sql_text, re.S):
        table, body = m.group(1), m.group(2)
        table_comment = ""
        cm = re.search(r"COMMENT='([^']*)'", sql_text[m.end():m.end() + 120])
        if cm:
            table_comment = cm.group(1)
        columns = []
        for line in body.split("\n"):
            line = line.strip().rstrip(",")
            if not line or line.startswith(("PRIMARY KEY", "UNIQUE KEY", "KEY ", "FULLTEXT",
                                            "CONSTRAINT", "INDEX")):
                continue
            cm2 = re.match(r"^(\w+)\s+([A-Za-z]+(?:\([\d,]+\))?)\s*(.*)$", line)
            if not cm2:
                continue
            col, sql_type, rest = cm2.group(1), cm2.group(2), cm2.group(3)
            comment = ""
            c3 = re.search(r"COMMENT\s+'([^']*)'", rest)
            if c3:
                comment = c3.group(1)
            not_null = "NOT NULL" in rest.upper()
            auto_inc = "AUTO_INCREMENT" in rest.upper()
            columns.append({
                "col": col, "type": java_type(sql_type), "comment": comment,
                "not_null": not_null, "auto_inc": auto_inc,
            })
        tables.append({"table": table, "comment": table_comment, "columns": columns})
    return tables


def build_entity(t):
    cls = pascal(t["table"][2:]) if t["table"].startswith("t_") else pascal(t["table"])
    imports = {"lombok.Data", "com.baomidou.mybatisplus.annotation.TableName"}
    used_types = {c["type"] for c in t["columns"]}
    for jt in used_types:
        if jt in IMPORTS_EXTRA:
            imports.add(IMPORTS_EXTRA[jt])
    if any(c["col"] == "id" and c["auto_inc"] for c in t["columns"]):
        imports.add("com.baomidou.mybatisplus.annotation.IdType")
        imports.add("com.baomidou.mybatisplus.annotation.TableId")
    if {"created_at", "updated_at"} & {c["col"] for c in t["columns"]}:
        imports.add("com.baomidou.mybatisplus.annotation.FieldFill")
        imports.add("com.baomidou.mybatisplus.annotation.TableField")

    order = sorted(imports, key=lambda x: (not x.startswith("java"), x))
    lines = ["package com.campus.market.entity;", ""]
    lines += [f"import {i};" for i in order]
    lines += ["", "/**", f" * {t['comment'] or cls}（表 {t['table']}）。", " */", "@Data",
              f'@TableName("{t["table"]}")', f"public class {cls} {{", ""]
    for c in t["columns"]:
        field = camel(c["col"])
        if c["comment"]:
            lines.append(f"    /** {c['comment']} */")
        if c["auto_inc"] and c["col"] == "id":
            lines.append("    @TableId(type = IdType.AUTO)")
        elif c["col"] == "created_at":
            lines.append("    @TableField(fill = FieldFill.INSERT)")
        elif c["col"] == "updated_at":
            lines.append("    @TableField(fill = FieldFill.INSERT_UPDATE)")
        lines.append(f"    private {c['type']} {field};")
        lines.append("")
    lines.append("}")
    return cls, "\n".join(lines) + "\n"


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    text = open(SQL, encoding="utf-8").read()
    tables = parse(text)
    written = []
    for t in tables:
        cls, code = build_entity(t)
        path = os.path.join(OUT_DIR, cls + ".java")
        open(path, "w", encoding="utf-8").write(code)
        written.append((cls, t["table"], len(t["columns"])))
    for cls, tbl, n in written:
        print(f"{cls:<22} <- {tbl:<22} {n} 列")
    print(f"\n共生成 {len(written)} 个实体类 -> {OUT_DIR}")


if __name__ == "__main__":
    main()
