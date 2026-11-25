package com.fuwuhyx.campusledger.util;

import android.util.Base64;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * PBKDF2WithHmacSHA256 + 随机盐哈希。
 * PBKDF2WithHmacSHA256 为 API 26 内置，API 24/25 自动降级 PBKDF2WithHmacSHA1；
 * 哈希串自带算法标识（algorithm:iterations:salt:hash），校验按串内算法恢复。
 */
public final class PasswordUtil {

    private static final String PRIMARY_ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String FALLBACK_ALGORITHM = "PBKDF2WithHmacSHA1";
    private static final int ITERATIONS = 100000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;

    private PasswordUtil() {
    }

    /** 6-32 位，且至少包含数字、小写字母、大写字母中的 2 种。 */
    public static boolean meetsComplexity(String password) {
        if (password == null || password.length() < 6 || password.length() > 32) {
            return false;
        }
        boolean digit = false;
        boolean lower = false;
        boolean upper = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c >= '0' && c <= '9') {
                digit = true;
            } else if (c >= 'a' && c <= 'z') {
                lower = true;
            } else if (c >= 'A' && c <= 'Z') {
                upper = true;
            }
        }
        int types = (digit ? 1 : 0) + (lower ? 1 : 0) + (upper ? 1 : 0);
        return types >= 2;
    }

    public static String hash(String password) {
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        String algorithm = PRIMARY_ALGORITHM;
        byte[] hash;
        try {
            hash = pbkdf2(password, salt, algorithm);
        } catch (NoSuchAlgorithmException e) {
            algorithm = FALLBACK_ALGORITHM;
            try {
                hash = pbkdf2(password, salt, algorithm);
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("PBKDF2 not supported", ex);
            }
        }
        return algorithm + ":" + ITERATIONS + ":"
                + Base64.encodeToString(salt, Base64.NO_WRAP) + ":"
                + Base64.encodeToString(hash, Base64.NO_WRAP);
    }

    public static boolean verify(String password, String stored) {
        if (password == null || stored == null) {
            return false;
        }
        String[] parts = stored.split(":");
        if (parts.length != 4) {
            return false;
        }
        int iterations;
        byte[] salt;
        byte[] expected;
        try {
            iterations = Integer.parseInt(parts[1]);
            salt = Base64.decode(parts[2], Base64.NO_WRAP);
            expected = Base64.decode(parts[3], Base64.NO_WRAP);
        } catch (IllegalArgumentException e) {
            return false;
        }
        byte[] actual;
        try {
            actual = pbkdf2(password, salt, iterations, parts[0]);
        } catch (NoSuchAlgorithmException e) {
            return false;
        } catch (RuntimeException e) {
            // 哈希串被篡改（如迭代次数非法）时按验证失败处理，避免登录崩溃
            return false;
        }
        return MessageDigest.isEqual(expected, actual);
    }

    private static byte[] pbkdf2(String password, byte[] salt, String algorithm)
            throws NoSuchAlgorithmException {
        return pbkdf2(password, salt, ITERATIONS, algorithm);
    }

    private static byte[] pbkdf2(String password, byte[] salt, int iterations, String algorithm)
            throws NoSuchAlgorithmException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
        try {
            SecretKeyFactory factory = SecretKeyFactory.getInstance(algorithm);
            return factory.generateSecret(spec).getEncoded();
        } catch (InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2 key spec error", e);
        } finally {
            spec.clearPassword();
        }
    }
}
