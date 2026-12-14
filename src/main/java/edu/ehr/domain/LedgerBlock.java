package edu.ehr.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "blockchain_blocks", uniqueConstraints = {
        @UniqueConstraint(columnNames = "height"),
        @UniqueConstraint(columnNames = "block_hash")
})
public class LedgerBlock {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private long height;

    @Column(name = "previous_hash", nullable = false, length = 64)
    private String previousHash;

    @Column(name = "transaction_hash", nullable = false, length = 64)
    private String transactionHash;

    @Column(name = "block_hash", nullable = false, length = 64, unique = true)
    private String blockHash;

    @Column(name = "validator_id", nullable = false, length = 80)
    private String validatorId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerBlock() { }

    public LedgerBlock(long height, String previousHash, String transactionHash,
                       String blockHash, String validatorId, Instant createdAt) {
        this.height = height;
        this.previousHash = previousHash;
        this.transactionHash = transactionHash;
        this.blockHash = blockHash;
        this.validatorId = validatorId;
        this.createdAt = createdAt;
    }

    public long getHeight() { return height; }
    public String getPreviousHash() { return previousHash; }
    public String getTransactionHash() { return transactionHash; }
    public String getBlockHash() { return blockHash; }
    public String getValidatorId() { return validatorId; }
    public Instant getCreatedAt() { return createdAt; }
}
