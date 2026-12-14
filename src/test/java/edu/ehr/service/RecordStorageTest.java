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
}
