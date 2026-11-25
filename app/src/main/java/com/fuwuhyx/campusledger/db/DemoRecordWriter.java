package com.fuwuhyx.campusledger.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fuwuhyx.campusledger.util.DateUtil;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 演示账单入库：一个事务内先删旧演示数据，再按原单/退款两轮写入。 */
final class DemoRecordWriter {

    private DemoRecordWriter() {
    }

    /** 写入演示账单，返回写入计划数 */
    static int write(DbHelper helper, List<DemoPlan> plans, long userId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(DbHelper.TABLE_RECORD, "user_id = ? AND is_demo = 1",
                    new String[]{String.valueOf(userId)});
            String createdAt = DateUtil.now();
            // 第一轮：普通账单与购物原单，先拿到自增 ID
            Map<DemoPlan, Long> insertedIds = new LinkedHashMap<>();
            for (DemoPlan plan : plans) {
                if (plan.originPlan != null) {
                    continue;
                }
                insertedIds.put(plan, insertPlan(db, plan, userId, createdAt, null));
            }
            // 第二轮：退款写入 origin_id，数据库层保留与原消费的硬关联
            for (DemoPlan plan : plans) {
                if (plan.originPlan == null) {
                    continue;
                }
                Long originId = insertedIds.get(plan.originPlan);
                if (originId == null) {
                    throw new IllegalStateException("退款找不到对应的原消费记录");
                }
                insertPlan(db, plan, userId, createdAt, originId);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return plans.size();
    }

    /** 插入单条演示账单；originId 非空时写入退款关联字段 */
    private static long insertPlan(SQLiteDatabase db, DemoPlan plan, long userId, String createdAt,
                                   Long originId) {
        ContentValues cv = new ContentValues();
        cv.put("user_id", userId);
        cv.put("type", plan.category.getType());
        cv.put("amount", plan.amountFen);
        cv.put("category_id", plan.category.getId());
        cv.put("record_date", plan.date);
        cv.put("record_time", plan.time);
        cv.put("payment_method", plan.paymentMethod);
        cv.put("remark", plan.remark);
        cv.put("created_at", createdAt);
        cv.put("is_demo", 1);
        if (originId != null && plan.originPlan != null) {
            cv.put("origin_id", originId);
            // 冗余存储原消费日期与金额，删除原单后仍可审计
            cv.put("origin_date", plan.originPlan.date);
            cv.put("origin_amount", plan.originPlan.amountFen);
        }
        return db.insertOrThrow(DbHelper.TABLE_RECORD, null, cv);
    }

    static int clear(Context context, long userId) {
        SQLiteDatabase db = DbHelper.getInstance(context).getWritableDatabase();
        return db.delete(DbHelper.TABLE_RECORD, "user_id = ? AND is_demo = 1",
                new String[]{String.valueOf(userId)});
    }

    static boolean hasDemoData(Context context, long userId) {
        Cursor c = DbHelper.getInstance(context).getReadableDatabase().rawQuery(
                "SELECT 1 FROM " + DbHelper.TABLE_RECORD
                        + " WHERE user_id = ? AND is_demo = 1 LIMIT 1",
                new String[]{String.valueOf(userId)});
        boolean exists = c.moveToFirst();
        c.close();
        return exists;
    }
}
