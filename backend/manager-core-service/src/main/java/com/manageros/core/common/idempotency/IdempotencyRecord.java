package com.manageros.core.common.idempotency;

import com.manageros.core.common.crypto.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "idempotency_records")
@IdClass(IdempotencyRecord.Key.class)
public class IdempotencyRecord {

    @Id
    @Column(name = "owner_id")
    private UUID ownerId;

    @Id
    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(nullable = false)
    private String operation;

    @Column(name = "request_hash", nullable = false)
    private String requestHash;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "response_enc")
    private String response;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyRecord() {
    }

    public IdempotencyRecord(UUID ownerId, String key, String operation, String requestHash, String response, Instant createdAt) {
        this.ownerId = ownerId;
        this.idempotencyKey = key;
        this.operation = operation;
        this.requestHash = requestHash;
        this.response = response;
        this.createdAt = createdAt;
    }

    public String getOperation() {
        return operation;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getResponse() {
        return response;
    }

    public record Key(UUID ownerId, String idempotencyKey) implements Serializable {
        public Key() {
            this(null, null);
        }
    }
}
