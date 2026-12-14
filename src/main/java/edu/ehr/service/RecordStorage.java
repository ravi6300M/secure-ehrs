package edu.ehr.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RecordStorage {
    private final Path directory;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public RecordStorage(@Value("${ehr.storage.directory:./ehr-data}") String directory,
                        @Value("${ehr.storage.key}") String encodedKey) {
        byte[] decoded = Base64.getDecoder().decode(encodedKey);
        if (decoded.length != 32) {
            throw new IllegalStateException("EHR_STORAGE_KEY must be Base64 for exactly 32 random bytes");
        }
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.key = new SecretKeySpec(decoded, "AES");
    }

    public String store(String id, byte[] plaintext) {
        try {
            Files.createDirectories(directory);
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ciphertext = cipher.doFinal(plaintext);
            byte[] stored = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, stored, 0, iv.length);
            System.arraycopy(ciphertext, 0, stored, iv.length, ciphertext.length);
            Files.write(pathFor(id), stored);
            return id;
        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt and store the record", exception);
        }
    }

    public byte[] read(String id) {
        try {
            byte[] stored = Files.readAllBytes(pathFor(id));
            if (stored.length < 28) {
                throw new IllegalStateException("Encrypted record is truncated");
            }
            byte[] iv = java.util.Arrays.copyOfRange(stored, 0, 12);
            byte[] ciphertext = java.util.Arrays.copyOfRange(stored, 12, stored.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return cipher.doFinal(ciphertext);
        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to decrypt the stored record", exception);
        }
    }

    public void delete(String id) {
        try {
            Files.deleteIfExists(pathFor(id));
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to delete the stored record", exception);
        }
    }

    public String encryptText(String plaintext) {
        if (plaintext == null || plaintext.isBlank()) return null;
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] value = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, value, 0, iv.length);
            System.arraycopy(encrypted, 0, value, iv.length, encrypted.length);
            return Base64.getEncoder().encodeToString(value);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt private profile data", exception);
        }
    }

    public String decryptText(String ciphertext) {
        if (ciphertext == null) return null;
        try {
            byte[] value = Base64.getDecoder().decode(ciphertext);
            if (value.length < 28) throw new IllegalStateException("Encrypted profile data is truncated");
            byte[] iv = java.util.Arrays.copyOfRange(value, 0, 12);
            byte[] encrypted = java.util.Arrays.copyOfRange(value, 12, value.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to decrypt private profile data", exception);
        }
    }

    private Path pathFor(String id) {
        if (!id.matches("[a-f0-9-]{36}")) {
            throw new IllegalArgumentException("Invalid storage identifier");
        }
        Path resolved = directory.resolve(id + ".enc").normalize();
        if (!resolved.getParent().equals(directory)) {
            throw new IllegalArgumentException("Invalid storage path");
        }
        return resolved;
    }
}
