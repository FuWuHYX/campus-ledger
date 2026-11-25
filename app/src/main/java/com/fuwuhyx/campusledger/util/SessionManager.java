package com.fuwuhyx.campusledger.util;

import android.content.Context;
import android.content.SharedPreferences;

/** SharedPreferences 管理登录状态与当前用户。 */
public class SessionManager {

    private static final String PREF_NAME = "campus_session";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_REMEMBER = "remember";

    private final SharedPreferences mPrefs;

    public SessionManager(Context context) {
        mPrefs = context.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public void saveLogin(long userId, String username) {
        mPrefs.edit()
                .putLong(KEY_USER_ID, userId)
                .putString(KEY_USERNAME, username)
                .apply();
    }

    /** 未登录返回 -1 */
    public long getUserId() {
        return mPrefs.getLong(KEY_USER_ID, -1);
    }

    public String getUsername() {
        return mPrefs.getString(KEY_USERNAME, "");
    }

    public boolean isLoggedIn() {
        return getUserId() != -1;
    }

    /** 记住登录：为 false 时下次冷启动不自动进入首页 */
    public void setRemember(boolean remember) {
        mPrefs.edit().putBoolean(KEY_REMEMBER, remember).apply();
    }

    public boolean isRemember() {
        return mPrefs.getBoolean(KEY_REMEMBER, true);
    }

    public void updateUsername(String newUsername) {
        mPrefs.edit().putString(KEY_USERNAME, newUsername).apply();
    }

    public void clear() {
        mPrefs.edit().clear().apply();
    }
}
