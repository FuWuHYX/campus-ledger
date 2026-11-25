package com.fuwuhyx.campusledger.db;

/** 排期用：某天要发生的特殊消费类型，金额与备注在落地时生成 */
final class DemoSpecialSpec {
    final int kind;

    DemoSpecialSpec(int kind) {
        this.kind = kind;
    }
}
