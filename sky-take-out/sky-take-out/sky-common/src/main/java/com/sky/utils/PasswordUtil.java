package com.sky.utils;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;

/**
 * 密码加密工具。
 * <p>
 * 新密码统一使用 PBKDF2-HMAC-SHA256（随机盐 + 10 万次迭代）存储，格式：
 * <pre>pbkdf2$迭代次数$base64(salt)$base64(hash)</pre>
 * <p>
 * 历史数据是课程原始的无盐 MD5（32 位十六进制），
 * {@link #matches(String, String)} 仍可校验，登录成功后可调用
 * {@link #needsUpgrade(String)} 判断并透明升级为新格式。
 */
public final class PasswordUtil {

    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final String PREFIX = "pbkdf2";
    private static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordUtil() {
    }

    /**
     * 生成新的密码摘要
     */
    public static String encode(String rawPassword) {
        if (rawPassword == null) {
            throw new IllegalArgumentException("password must not be null");
        }
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] hash = pbkdf2(rawPassword.toCharArray(), salt, ITERATIONS, KEY_BITS);
        return PREFIX + "$" + ITERATIONS
                + "$" + Base64.getEncoder().encodeToString(salt)
                + "$" + Base64.getEncoder().encodeToString(hash);
    }

    /**
     * 校验明文密码与库中存储值是否匹配，兼容历史 MD5 数据
     */
    public static boolean matches(String rawPassword, String storedPassword) {
        if (rawPassword == null || storedPassword == null || storedPassword.isEmpty()) {
            return false;
        }
        if (isPbkdf2(storedPassword)) {
            String[] parts = storedPassword.split("\\$");
            if (parts.length != 4) {
                return false;
            }
            try {
                int iterations = Integer.parseInt(parts[1]);
                byte[] salt = Base64.getDecoder().decode(parts[2]);
                byte[] expected = Base64.getDecoder().decode(parts[3]);
                byte[] actual = pbkdf2(rawPassword.toCharArray(), salt, iterations, expected.length * 8);
                return MessageDigest.isEqual(expected, actual);
            } catch (RuntimeException ex) {
                return false;
            }
        }
        // 历史数据：无盐 MD5
        byte[] expected = storedPassword.toLowerCase().getBytes();
        byte[] actual = md5Hex(rawPassword).getBytes();
        return MessageDigest.isEqual(expected, actual);
    }

    /**
     * 是否需要把旧格式升级成 PBKDF2（登录成功后调用）
     */
    public static boolean needsUpgrade(String storedPassword) {
        return storedPassword != null && !storedPassword.isEmpty() && !isPbkdf2(storedPassword);
    }

    private static boolean isPbkdf2(String storedPassword) {
        return storedPassword.startsWith(PREFIX + "$");
    }

    private static byte[] pbkdf2(char[] password, byte[] salt, int iterations, int keyBits) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, keyBits);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException ex) {
            throw new IllegalStateException("密码加密失败", ex);
        } finally {
            spec.clearPassword();
        }
    }

    private static String md5Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("MD5").digest(value.getBytes());
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("MD5 不可用", ex);
        }
    }
}
