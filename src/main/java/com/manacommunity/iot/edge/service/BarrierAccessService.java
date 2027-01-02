package com.manacommunity.iot.edge.service;

import com.manacommunity.iot.edge.entity.BarrierValidationCache;
import com.manacommunity.iot.edge.repository.BarrierValidationCacheRepository;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class BarrierAccessService {

    private final BarrierValidationCacheRepository cacheRepository;

    private static final Duration CLOUD_TIMEOUT = Duration.ofMillis(200);
    private static final Duration CACHE_TTL = Duration.ofHours(24);

    private final ConcurrentHashMap<String, BarrierDecision> localHotCache = new ConcurrentHashMap<>();
    private final ExecutorService validationExecutor = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors()));

    public BarrierDecision validateAccess(Long communityId, String credentialType, String credentialValue) {
        long startNanos = System.nanoTime();
        String cacheKey = communityId + ":" + credentialType + ":" + credentialValue;

        BarrierDecision hotCacheHit = localHotCache.get(cacheKey);
        if (hotCacheHit != null && hotCacheHit.validUntil().isAfter(Instant.now())) {
            long elapsed = (System.nanoTime() - startNanos) / 1_000_000;
            return hotCacheHit.withLatency(elapsed);
        }

        Future<BarrierDecision> cloudFuture = validationExecutor.submit(() -> {
            throw new IllegalStateException("Barrier authorization provider is not configured");
        });

        try {
            BarrierDecision cloudResult = cloudFuture.get(CLOUD_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            localHotCache.put(cacheKey, cloudResult);
            return cloudResult.withLatency((System.nanoTime() - startNanos) / 1_000_000);
        } catch (TimeoutException e) {
            cloudFuture.cancel(true);
            return fallbackToCache(communityId, credentialType, credentialValue, startNanos);
        } catch (Exception e) {
            return fallbackToCache(communityId, credentialType, credentialValue, startNanos);
        }
    }

    private BarrierDecision fallbackToCache(Long communityId, String credentialType,
                                            String credentialValue, long startNanos) {
        Optional<BarrierValidationCache> cached = cacheRepository
                .findByCommunityIdAndCredentialTypeAndCredentialValue(communityId, credentialType, credentialValue);

        long elapsed = (System.nanoTime() - startNanos) / 1_000_000;
        if (cached.isPresent() && cached.get().getValidUntil().isAfter(Instant.now())) {
            BarrierValidationCache entry = cached.get();
            return new BarrierDecision(entry.getAction(), entry.getResidentName(), entry.getFlatNo(),
                    false, entry.getValidUntil(), elapsed);
        }
        return new BarrierDecision("HOLD", null, null, false, Instant.now(), elapsed);
    }

    @Transactional
    public void syncCacheForCommunity(Long communityId, List<CacheEntry> entries) {
        if (communityId == null || communityId <= 0) {
            throw new IllegalArgumentException("A valid community is required for cache synchronization");
        }
        if (entries == null) {
            throw new IllegalArgumentException("Cache entries are required");
        }
        cacheRepository.deleteByCommunityId(communityId);
        String prefix = communityId + ":";
        localHotCache.keySet().removeIf(key -> key.startsWith(prefix));

        for (CacheEntry entry : entries) {
            if (entry == null) throw new IllegalArgumentException("Cache entries cannot contain null items");
            String action = entry.action() == null ? "" : entry.action().trim().toUpperCase(Locale.ROOT);
            if (!"OPEN".equals(action) && !"HOLD".equals(action)) {
                throw new IllegalArgumentException("Cache action must be OPEN or HOLD");
            }
            BarrierValidationCache cache = cacheRepository
                    .findByCommunityIdAndCredentialTypeAndCredentialValue(
                            communityId, entry.credentialType(), entry.credentialValue())
                    .orElse(BarrierValidationCache.builder()
                            .communityId(communityId)
                            .credentialType(entry.credentialType())
                            .credentialValue(entry.credentialValue())
                            .build());
            cache.setResidentName(entry.residentName());
            cache.setFlatNo(entry.flatNo());
            cache.setAction(action);
            cache.setValidUntil(Instant.now().plus(CACHE_TTL));
            cache.setSyncedAt(Instant.now());
            cacheRepository.save(cache);

            String cacheKey = communityId + ":" + entry.credentialType() + ":" + entry.credentialValue();
            localHotCache.put(cacheKey, new BarrierDecision(action, entry.residentName(),
                    entry.flatNo(), true, Instant.now().plus(CACHE_TTL), 0));
        }
    }

    @Transactional
    public void purgeExpiredCache() {
        cacheRepository.deleteByValidUntilBefore(Instant.now());
    }

    public CacheStats getCacheStats(Long communityId) {
        long dbEntries = cacheRepository.countByCommunityId(communityId);
        long hotEntries = localHotCache.keySet().stream()
                .filter(k -> k.startsWith(communityId + ":"))
                .count();
        return new CacheStats(dbEntries, hotEntries);
    }

    public record BarrierDecision(String action, String residentName, String flatNo,
                                  boolean cloudVerified, Instant validUntil, long latencyMs) {
        public BarrierDecision withLatency(long ms) {
            return new BarrierDecision(action, residentName, flatNo, cloudVerified, validUntil, ms);
        }
    }

    public record CacheEntry(
            @NotBlank @Size(max = 20) String credentialType,
            @NotBlank @Size(max = 100) String credentialValue,
            @Size(max = 100) String residentName,
            @Size(max = 20) String flatNo,
            @NotBlank @Pattern(regexp = "(?i)OPEN|HOLD") String action) {}

    public record CacheStats(long dbCacheEntries, long hotCacheEntries) {}
}
