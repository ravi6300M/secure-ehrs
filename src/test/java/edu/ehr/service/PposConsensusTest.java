package edu.ehr.service;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class PposConsensusTest {
    private final PposConsensus consensus = new PposConsensus();

    @Test
    void selectionIsDeterministicAndExcludesZeroStake() {
        var validators = List.of(new PposConsensus.Validator("zero", 0),
                new PposConsensus.Validator("large", 100), new PposConsensus.Validator("small", 1));
        assertEquals(consensus.select("same-seed", validators), consensus.select("same-seed", validators));
        assertNotEquals("zero", consensus.select("same-seed", validators).id());
    }

    @Test
    void selectionRejectsMissingEligibleStake() {
        assertThrows(IllegalStateException.class,
                () -> consensus.select("seed", List.of(new PposConsensus.Validator("inactive", 0))));
    }
}
