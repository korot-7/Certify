package ru.certify.crypto;

import org.springframework.stereotype.Service;
import ru.certify.common.Json;
import ru.certify.config.AppProperties;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

@Service
public class CryptoService {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec masterKey;
    private final SecretKeySpec hmacKey;

    public CryptoService(AppProperties props) {
        byte[] master = Base64.getDecoder().decode(props.crypto().masterKey());
        if (master.length != 32) {
            throw new IllegalStateException("CRYPTO_MASTER_KEY must be 32 bytes in base64");
        }
        this.masterKey = new SecretKeySpec(master, "AES");
        this.hmacKey = new SecretKeySpec(props.crypto().hmacKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public record SealedCode(byte[] ciphertext, byte[] dekEncrypted) {
    }

    public record CodeSecret(String code, String pin) {
    }

    public SealedCode sealCode(String code, String pin) {
        byte[] dek = new byte[32];
        random.nextBytes(dek);
        Map<String, String> payload = new HashMap<>();
        payload.put("code", code);
        payload.put("pin", pin);
        byte[] ciphertext = encrypt(new SecretKeySpec(dek, "AES"), Json.write(payload).getBytes(StandardCharsets.UTF_8));
        byte[] dekEncrypted = encrypt(masterKey, dek);
        return new SealedCode(ciphertext, dekEncrypted);
    }

    public CodeSecret openCode(byte[] ciphertext, byte[] dekEncrypted) {
        byte[] dek = decrypt(masterKey, dekEncrypted);
        Map<String, Object> payload = Json.map(new String(decrypt(new SecretKeySpec(dek, "AES"), ciphertext), StandardCharsets.UTF_8));
        Object pin = payload.get("pin");
        return new CodeSecret((String) payload.get("code"), pin == null ? null : pin.toString());
    }

    public byte[] encryptSecret(String value) {
        return encrypt(masterKey, value.getBytes(StandardCharsets.UTF_8));
    }

    public String decryptSecret(byte[] value) {
        return new String(decrypt(masterKey, value), StandardCharsets.UTF_8);
    }

    public String fingerprint(String code) {
        String normalized = code.replaceAll("[\\s-]", "").toUpperCase();
        return HexFormat.of().formatHex(hmac(normalized.getBytes(StandardCharsets.UTF_8)));
    }

    public byte[] hmac(byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmacKey);
            return mac.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        random.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }

    public String randomDigits(int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < length; i++) {
            sb.append(random.nextInt(10));
        }
        return sb.toString();
    }

    private byte[] encrypt(SecretKeySpec key, byte[] plain) {
        try {
            byte[] nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] encrypted = cipher.doFinal(plain);
            return ByteBuffer.allocate(nonce.length + encrypted.length).put(nonce).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] decrypt(SecretKeySpec key, byte[] sealed) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed, 0, NONCE_BYTES));
            return cipher.doFinal(sealed, NONCE_BYTES, sealed.length - NONCE_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
