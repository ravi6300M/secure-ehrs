package edu.ehr.service;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordStorageTest {
    @TempDir
    java.nio.file.Path tempDir;

    @Test
    void encryptsAndDecryptsStoredPayload() throws Exception {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        RecordStorage storage = new RecordStorage(tempDir.toString(), key);
        String id = "550e8400-e29b-41d4-a716-446655440000";
        byte[] data = "synthetic example".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        storage.store(id, data);

        assertFalse(java.util.Arrays.equals(data, Files.readAllBytes(tempDir.resolve(id + ".enc"))));
        assertArrayEquals(data, storage.read(id));
    }

    @Test
    void rejectsPathTraversalIdentifiers() {
        RecordStorage storage = new RecordStorage(tempDir.toString(),
                Base64.getEncoder().encodeToString(new byte[32]));
        assertThrows(IllegalArgumentException.class, () -> storage.store("..\\outside", new byte[] {1}));
    }

    @Test
    void decryptsWithRetainedOldKeyAndEncryptsWithTheNewActiveKey() {
        String oldKey = Base64.getEncoder().encodeToString(new byte[32]);
        byte[] newBytes = new byte[32];
        java.util.Arrays.fill(newBytes, (byte) 7);
        String newKey = Base64.getEncoder().encodeToString(newBytes);
        RecordStorage beforeRotation = new RecordStorage(tempDir.toString(), oldKey, "", "old");
        String id = "550e8400-e29b-41d4-a716-446655440000";
        byte[] oldPayload = "old synthetic record".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        beforeRotation.store(id, oldPayload);

        String keyRing = "old:" + oldKey + ",new:" + newKey;
        RecordStorage afterRotation = new RecordStorage(tempDir.toString(), "", keyRing, "new");
        assertArrayEquals(oldPayload, afterRotation.read(id));
        String encryptedText = afterRotation.encryptText("rotated profile value");
        assertEquals("rotated profile value", afterRotation.decryptText(encryptedText));
    }
}
