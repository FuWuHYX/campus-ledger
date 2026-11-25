package com.fuwuhyx.campusledger.db;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.ArrayList;
import java.util.List;

/** 月度预算 DAO。UNIQUE(user_id, month)，重复设置即覆盖。 */
public class BudgetDao {

    private final DbHelper mHelper;

    public BudgetDao(DbHelper helper) {
        mHelper = helper;
    }

    /** CONFLICT_REPLACE 实现 upsert，兼容 minSdk 24（SQLite 3.24 的 UPSERT 语法不可用） */
    public boolean setBudget(long userId, String month, long amount) {
        return setBudget(mHelper.getWritableDatabase(), userId, month, amount);
    }

    /** 事务内 upsert，供完整备份恢复使用，调用方负责事务边界 */
    public boolean setBudget(SQLiteDatabase db, long userId, String month, long amount) {
        if (amount <= 0 || amount > MoneyUtil.MAX_FEN) {
            return false;
        }
        ContentValues cv = new ContentValues();
        cv.put("user_id", userId);
        cv.put("month", month);
        cv.put("amount", amount);
        long id = db.insertWithOnConflict(
                DbHelper.TABLE_BUDGET, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        return id != -1;
    }

    /** 查询本人全部月份预算，按月份升序，用于完整备份 */
    public List<MonthlyBudget> listByUser(long userId) {
        List<MonthlyBudget> list = new ArrayList<>();
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_BUDGET,
                new String[]{"id", "user_id", "month", "amount"},
                "user_id = ?",
                new String[]{String.valueOf(userId)},
                null, null, "month ASC");
        while (c.moveToNext()) {
            list.add(new MonthlyBudget(c.getLong(0), c.getLong(1), c.getString(2), c.getLong(3)));
        }
        c.close();
        return list;
    }

    /** 清除本人某月预算，返回是否删除成功 */
    public boolean clearBudget(long userId, String month) {
        int rows = mHelper.getWritableDatabase().delete(
                DbHelper.TABLE_BUDGET,
                "user_id = ? AND month = ?",
                new String[]{String.valueOf(userId), month});
        return rows > 0;
    }

    /** 无预算记录时返回 null */
    public MonthlyBudget getBudget(long userId, String month) {
        Cursor c = mHelper.getReadableDatabase().query(
                DbHelper.TABLE_BUDGET,
                new String[]{"id", "user_id", "month", "amount"},
                "user_id = ? AND month = ?",
                new String[]{String.valueOf(userId), month},
                null, null, null);
        MonthlyBudget budget = null;
        if (c.moveToFirst()) {
            budget = new MonthlyBudget(c.getLong(0), c.getLong(1), c.getString(2), c.getLong(3));
        }
        c.close();
        return budget;
    }
}
