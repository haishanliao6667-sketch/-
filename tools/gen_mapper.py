# -*- coding: utf-8 -*-
"""为 entity 包下的每个实体生成对应的 BaseMapper 接口。"""
import os
import re

BASE = (r"D:\dp工作区\校园集市_校园闲置交易与社区平台\03_代码"
        r"\campus-market-server\src\main\java\com\campus\market")
ENTITY_DIR = os.path.join(BASE, "entity")
MAPPER_DIR = os.path.join(BASE, "mapper")

TEMPLATE = """package com.campus.market.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.market.entity.{cls};
import org.apache.ibatis.annotations.Mapper;

/**
 * {cls} 数据访问接口。
 * <p>通用 CRUD 由 MyBatis-Plus 的 BaseMapper 提供；复杂查询写在 XML 或自定义方法中。</p>
 */
@Mapper
public interface {cls}Mapper extends BaseMapper<{cls}> {{
}}
"""


def main():
    os.makedirs(MAPPER_DIR, exist_ok=True)
    count = 0
    for name in sorted(os.listdir(ENTITY_DIR)):
        if not name.endswith(".java"):
            continue
        cls = name[:-5]
        path = os.path.join(MAPPER_DIR, cls + "Mapper.java")
        with open(path, "w", encoding="utf-8") as f:
            f.write(TEMPLATE.format(cls=cls))
        count += 1
    print(f"生成 {count} 个 Mapper 接口 -> {MAPPER_DIR}")


if __name__ == "__main__":
    main()
