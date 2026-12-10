package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.transfer.Transfer;
import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.model.transfer.exception.IdempotencyKeyConflictException;
import com.springboot.accounts_service.repository.TransferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final String REDIS_KEY_PREFIX = "transfer:idempotency:";

    private final StringRedisTemplate stringRedisTemplate;
    private final TransferService transferService;
    private final TransferRepository transferRepository;

    public IdempotencyService(StringRedisTemplate stringRedisTemplate, TransferService transferService, TransferRepository transferRepository) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.transferService = transferService;
        this.transferRepository = transferRepository;
    }

    public Transfer createTransfer(Long userId, UUID idempotencyKey, TransferEntry data) {

        var redisKey = REDIS_KEY_PREFIX + idempotencyKey;
        var requestHash = calculateHash(userId, data);

        var cached = readFromRedis(redisKey);
        if (cached.isPresent()) {
            ensureSameRequest(cached.get().requestHash(), requestHash);
            return transferService.fetchTransfer(userId, cached.get().transferId());
        }

        var existingTransfer = transferRepository.findByIdempotencyKey(idempotencyKey);
        if (existingTransfer.isPresent()) {
            var transfer = existingTransfer.get();
            ensureSameRequest(transfer.getRequestHash(), requestHash);
            saveToRedis(redisKey, requestHash, transfer.getId());
            return transfer;
        }

        Transfer transfer;
        try {
            transfer = transferService.createTransfer(userId, idempotencyKey, data, requestHash);
        } catch (DataIntegrityViolationException ex) {
            var winner = transferRepository.findByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> ex);
            ensureSameRequest(winner.getRequestHash(), requestHash);
            transfer = winner;
        }

        saveToRedis(redisKey, requestHash, transfer.getId());

        return transfer;
    }

    private Optional<CachedTransfer> readFromRedis(String redisKey) {
        try {
            var value = stringRedisTemplate.opsForValue().get(redisKey);
            if (value == null) {
                return Optional.empty();
            }

            var parts = value.split("\\|");
            return Optional.of(new CachedTransfer(parts[0], Long.parseLong(parts[1])));
        } catch (RuntimeException ex) {
            log.warn("Could not read idempotency key {} from Redis. Falling back to the database.", redisKey, ex);
            return Optional.empty();
        }
    }

    private void saveToRedis(String redisKey, String requestHash, Long transferId) {
        try {
            stringRedisTemplate.opsForValue().set(redisKey, requestHash + "|" + transferId, IDEMPOTENCY_TTL);
        } catch (RuntimeException ex) {
            log.warn("Could not save idempotency key {} to Redis.", redisKey, ex);
        }
    }

    private void ensureSameRequest(String storedHash, String requestHash) {
        if (!requestHash.equals(storedHash)) {
            throw new IdempotencyKeyConflictException();
        }
    }

    private record CachedTransfer(String requestHash, Long transferId) {}

    private String calculateHash(Long userId, TransferEntry data) {
        var canonical = "TRANSFER|%d|%d|%d|%s".formatted(
                userId,
                data.fromAccountId(),
                data.toAccountId(),
                data.amount().setScale(2).toPlainString()
        );

        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available.", ex);
        }
    }
}
