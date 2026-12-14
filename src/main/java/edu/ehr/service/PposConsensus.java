package edu.ehr.service;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class PposConsensus {
    public record Validator(String id, long stakeUnits) { }

    public Validator select(String seed, List<Validator> validators) {
        List<Validator> eligible = validators.stream()
                .filter(v -> v.id() != null && !v.id().isBlank() && v.stakeUnits() > 0)
                .sorted(Comparator.comparing(Validator::id))
                .toList();
        if (eligible.isEmpty()) {
            throw new IllegalStateException("No eligible validator stake is configured");
        }
        long total = 0;
        for (Validator validator : eligible) {
            total = Math.addExact(total, validator.stakeUnits());
        }
        byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
        long ticket = new BigInteger(1, digest).mod(BigInteger.valueOf(total)).longValueExact();
        for (Validator validator : eligible) {
            if (ticket < validator.stakeUnits()) {
                return validator;
            }
            ticket -= validator.stakeUnits();
        }
        throw new IllegalStateException("Validator selection failed");
    }
}
