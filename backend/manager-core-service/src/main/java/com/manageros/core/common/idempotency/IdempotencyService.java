package com.manageros.core.common.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manageros.core.common.crypto.Hashing;
import com.manageros.core.common.error.BadRequestException;
import com.manageros.core.common.error.ConflictException;
import com.manageros.core.common.time.TimeService;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Client-generated idempotency keys protect creation requests from duplicate submission (double taps,
 * offline retries). The first successful response is stored (encrypted) and replayed for retries
 * with the same key and payload; a different payload with the same key is rejected.
 */
@Service
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final ObjectMapper mapper;
    private final TimeService time;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper mapper, TimeService time) {
        this.repository = repository;
        this.mapper = mapper;
        this.time = time;
    }

    /** Must be called inside the business transaction so the key and the created records commit together. */
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T execute(UUID ownerId, String key, String operation, Object request, Class<T> responseType,
                         Supplier<T> action) {
        if (key == null || key.isBlank()) {
            return action.get();
        }
        if (key.length() > 100 || !key.matches("[A-Za-z0-9_\\-:.]+")) {
            throw new BadRequestException("invalid-idempotency-key", "Invalid Idempotency-Key header");
        }
        String requestHash = Hashing.sha256Hex(operation + ":" + toJson(request));
        Optional<IdempotencyRecord> existing = repository.findByOwnerIdAndIdempotencyKey(ownerId, key);
        if (existing.isPresent()) {
            return replay(existing.get(), operation, requestHash, responseType);
        }
        T result = action.get();
        try {
            repository.saveAndFlush(new IdempotencyRecord(ownerId, key, operation, requestHash, toJson(result), time.now()));
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key won the race; this transaction rolls back.
            throw new ConflictException("idempotency-in-progress", "A request with this idempotency key is already being processed");
        }
        return result;
    }

    private <T> T replay(IdempotencyRecord record, String operation, String requestHash, Class<T> type) {
        if (!record.getOperation().equals(operation) || !record.getRequestHash().equals(requestHash)) {
            throw new ConflictException("idempotency-key-reused", "Idempotency key was already used for a different request");
        }
        try {
            return mapper.readValue(record.getResponse(), type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored idempotent response could not be read", e);
        }
    }

    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
