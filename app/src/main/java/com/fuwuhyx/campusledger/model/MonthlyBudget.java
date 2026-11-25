package com.fuwuhyx.campusledger.model;

/** 月度预算实体。按 user_id + month 唯一，金额单位为整数分。 */
public class MonthlyBudget {

    private long id;
    private long userId;
    /** 月份，格式 yyyy-MM */
    private String month;
    private long amount;

    public MonthlyBudget() {
    }

    public MonthlyBudget(long id, long userId, String month, long amount) {
        this.id = id;
        this.userId = userId;
        this.month = month;
        this.amount = amount;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    public String getMonth() {
        return month;
    }

    public void setMonth(String month) {
        this.month = month;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }
}
