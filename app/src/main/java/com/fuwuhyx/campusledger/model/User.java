package com.fuwuhyx.campusledger.model;

/** 用户表实体。password 字段保存的是 PBKDF2 哈希串，不保存明文。 */
public class User {

    private long id;
    /** 对外账号编号（6 位数字字符串），创建后不可修改 */
    private String accountNo;
    private String username;
    private String password;
    private String phone;
    private int gender;
    private int avatarColor;
    private String createdAt;

    public User() {
    }

    public User(long id, String accountNo, String username, String password, String phone,
                int gender, int avatarColor, String createdAt) {
        this.id = id;
        this.accountNo = accountNo;
        this.username = username;
        this.password = password;
        this.phone = phone;
        this.gender = gender;
        this.avatarColor = avatarColor;
        this.createdAt = createdAt;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getAccountNo() {
        return accountNo;
    }

    public void setAccountNo(String accountNo) {
        this.accountNo = accountNo;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public int getGender() {
        return gender;
    }

    public void setGender(int gender) {
        this.gender = gender;
    }

    public int getAvatarColor() {
        return avatarColor;
    }

    public void setAvatarColor(int avatarColor) {
        this.avatarColor = avatarColor;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }
}
