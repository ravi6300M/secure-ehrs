package edu.ehr.service;

import edu.ehr.domain.LedgerBlock;
import edu.ehr.repo.LedgerBlockRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService {
    private final LedgerBlockRepository blocks;
    private final PposConsensus consensus;
    private final List<PposConsensus.Validator> validators;

    public LedgerService(LedgerBlockRepository blocks, PposConsensus consensus,
                         @Value("${ehr.ppos.validators:local-validator:1}") String config) {
        this.blocks = blocks;
        this.consensus = consensus;
        this.validators = java.util.Arrays.stream(config.split(","))
                .map(item -> item.split(":", 2))
                .filter(parts -> parts.length == 2)
                .map(parts -> new PposConsensus.Validator(parts[0].trim(), Long.parseLong(parts[1].trim())))
                .toList();
    }

    @Transactional
    public synchronized LedgerBlock append(String eventHash) {
        Instant now = Instant.now();
        LedgerBlock previous = blocks.findTopByOrderByHeightDesc().orElse(null);
        long height = previous == null ? 0 : previous.getHeight() + 1;
        String previousHash = previous == null ? "0".repeat(64) : previous.getBlockHash();
        PposConsensus.Validator validator = consensus.select(height + ":" + eventHash, validators);
        String blockHash = Hashing.sha256(height + "|" + previousHash + "|" + eventHash + "|"
                + validator.id() + "|" + now.toEpochMilli());
        return blocks.save(new LedgerBlock(height, previousHash, eventHash, blockHash, validator.id(), now));
    }

    @Transactional(readOnly = true)
    public boolean verify() {
        List<LedgerBlock> chain = blocks.findAll().stream()
                .sorted(java.util.Comparator.comparingLong(LedgerBlock::getHeight)).toList();
        String expectedPrevious = "0".repeat(64);
        long expectedHeight = 0;
        for (LedgerBlock block : chain) {
            if (block.getHeight() != expectedHeight || !block.getPreviousHash().equals(expectedPrevious)) {
                return false;
            }
            String expectedHash = Hashing.sha256(block.getHeight() + "|" + expectedPrevious + "|"
                    + block.getTransactionHash() + "|" + block.getValidatorId() + "|"
                    + block.getCreatedAt().toEpochMilli());
            if (!expectedHash.equals(block.getBlockHash())) {
                return false;
            }
            expectedPrevious = block.getBlockHash();
            expectedHeight++;
        }
        return true;
    }

    @Transactional(readOnly = true)
    public List<LedgerBlock> allBlocks() {
        return blocks.findAll().stream().sorted(java.util.Comparator.comparingLong(LedgerBlock::getHeight)).toList();
    }
}
