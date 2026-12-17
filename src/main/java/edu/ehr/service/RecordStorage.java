package edu.ehr.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.nio.ByteBuffer;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class RecordStorage {
    private static final byte[] ENVELOPE_MAGIC = new byte[] {'E', 'H', 'R', 'K'};
    private final Path directory;
    private final Map<String, SecretKeySpec> keys;
    private final String activeKeyId;
    private final SecureRandom random = new SecureRandom();

    RecordStorage(String directory, String encodedKey) {
        this(directory, encodedKey, "", "active");
    }

    @Autowired
    public RecordStorage(@Value("${ehr.storage.directory:./ehr-data}") String directory,
                        @Value("${ehr.storage.key:}") String encodedKey,
                        @Value("${ehr.storage.keys:}") String encodedKeyRing,
                        @Value("${ehr.storage.active-key-id:active}") String activeKeyId) {
        this.directory = Path.of(directory).toAbsolutePath().normalize();
        this.activeKeyId = activeKeyId;
        this.keys = parseKeys(encodedKeyRing, encodedKey, activeKeyId);
        if (!keys.containsKey(activeKeyId)) {
            throw new IllegalStateException("EHR_STORAGE_ACTIVE_KEY_ID must exist in EHR_STORAGE_KEYS");
        }
    }

    public String store(String id, byte[] plaintext) {
        try {
            Files.createDirectories(directory);
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Files.write(pathFor(id), encryptEnvelope(plaintext, iv));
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
            return decryptEnvelope(stored);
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
            return Base64.getEncoder().encodeToString(encryptEnvelope(plaintext.getBytes(StandardCharsets.UTF_8), iv));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt private profile data", exception);
        }
    }

    public String decryptText(String ciphertext) {
        if (ciphertext == null) return null;
        try {
            byte[] value = Base64.getDecoder().decode(ciphertext);
            return new String(decryptEnvelope(value), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to decrypt private profile data", exception);
        }
    }

    private byte[] encryptEnvelope(byte[] plaintext, byte[] iv) throws GeneralSecurityException {
        byte[] keyName = activeKeyId.getBytes(StandardCharsets.US_ASCII);
        if (keyName.length == 0 || keyName.length > 64) throw new IllegalStateException("Invalid storage key ID");
        ByteBuffer headerBuffer = ByteBuffer.allocate(5 + keyName.length);
        headerBuffer.put(ENVELOPE_MAGIC).put((byte) keyName.length).put(keyName);
        byte[] header = headerBuffer.array();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keys.get(activeKeyId), new GCMParameterSpec(128, iv));
        cipher.updateAAD(header);
        byte[] ciphertext = cipher.doFinal(plaintext);
        ByteBuffer output = ByteBuffer.allocate(header.length + iv.length + ciphertext.length);
        return output.put(header).put(iv).put(ciphertext).array();
    }

    private byte[] decryptEnvelope(byte[] value) throws GeneralSecurityException {
        if (value.length < 28) throw new IllegalStateException("Encrypted record is truncated");
        boolean enveloped = value.length >= 5 && java.util.Arrays.equals(
                java.util.Arrays.copyOfRange(value, 0, 4), ENVELOPE_MAGIC);
        if (enveloped) {
            int keyNameLength = value[4] & 0xff;
            int headerLength = 5 + keyNameLength;
            if (keyNameLength == 0 || keyNameLength > 64 || value.length < headerLength + 28) {
                throw new IllegalStateException("Encrypted record header is invalid");
            }
            String keyId = new String(value, 5, keyNameLength, StandardCharsets.US_ASCII);
            SecretKeySpec key = keys.get(keyId);
            if (key == null) throw new IllegalStateException("Storage key is unavailable: " + keyId);
            byte[] iv = java.util.Arrays.copyOfRange(value, headerLength, headerLength + 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(java.util.Arrays.copyOfRange(value, 0, headerLength));
            return cipher.doFinal(value, headerLength + 12, value.length - headerLength - 12);
        }
        // Legacy values had no key ID. Try configured keys to support staged rotation.
        byte[] iv = java.util.Arrays.copyOfRange(value, 0, 12);
        for (SecretKeySpec key : keys.values()) {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
                return cipher.doFinal(value, 12, value.length - 12);
            } catch (GeneralSecurityException ignored) { }
        }
        throw new GeneralSecurityException("No configured storage key could decrypt the legacy value");
    }

    private Map<String, SecretKeySpec> parseKeys(String keyRing, String legacyKey, String fallbackId) {
        Map<String, SecretKeySpec> result = new LinkedHashMap<>();
        String source = keyRing == null ? "" : keyRing.trim();
        if (!source.isEmpty()) {
            for (String entry : source.split(",")) {
                String[] pair = entry.trim().split(":", 2);
                if (pair.length != 2 || !pair[0].matches("[A-Za-z0-9_-]{1,64}")) {
                    throw new IllegalStateException("EHR_STORAGE_KEYS entries must use key-id:base64 format");
                }
                result.put(pair[0], decodeKey(pair[1]));
            }
        } else if (legacyKey != null && !legacyKey.isBlank()) {
            result.put(fallbackId, decodeKey(legacyKey));
        } else {
            throw new IllegalStateException("Configure EHR_STORAGE_KEYS or EHR_STORAGE_KEY");
        }
        return Map.copyOf(result);
    }

    private SecretKeySpec decodeKey(String encoded) {
        byte[] decoded;
        try { decoded = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException exception) { throw new IllegalStateException("Storage key must be Base64", exception); }
        if (decoded.length != 32) throw new IllegalStateException("Each storage key must decode to exactly 32 random bytes");
        return new SecretKeySpec(decoded, "AES");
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
