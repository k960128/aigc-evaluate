package com.kant.llm.eval.fingerprint.engine;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.kant.llm.eval.fingerprint.dto.resp.NegativeFingerprintEntity;
import com.kant.llm.eval.fingerprint.dto.resp.PositiveFingerprintEntity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 指纹缓存管理器
 * <p>
 * 核心设计：按 risk_details_id 分组管理正/负向指纹缓存。
 * 每个 risk_details_id 拥有独立的 Cache 实例，避免不同风险类别之间的数据污染，
 * 同时支持按类别独立刷新和淘汰。
 * <p>
 * Key: 归一化后的SHA-256 Hash
 * Value: 指纹元信息（原文、分类等）
 */
@Slf4j
@Component
public class FingerprintCacheManager {

    /** 热更新时新建缓存的兜底容量上限 */
    private static final int DEFAULT_CACHE_MAX_SIZE = 10_000;

    /** 新建缓存时为热更新预留的额外容量 */
    private static final int RESERVE_SIZE = 100;

    /**
     * 正向指纹缓存（按 riskDetailsId 分组）
     * Key: riskDetailsId, Value: 该分类下 归一化Hash → 正向指纹实体
     */
    private final ConcurrentHashMap<Long, Cache<String, PositiveFingerprintEntity>> positiveFpCacheMap =
            new ConcurrentHashMap<>();

    /**
     * 负向指纹缓存（按 riskDetailsId 分组）
     * Key: riskDetailsId, Value: 该分类下 归一化Hash → 负向指纹实体
     */
    private final ConcurrentHashMap<Long, Cache<String, NegativeFingerprintEntity>> negativeFpCacheMap =
            new ConcurrentHashMap<>();


    // ==================== 启动预热 / 全量加载 ====================

    /**
     * 启动时全量加载正向指纹到分组缓存。
     *
     * @param allPositiveFps 从 DB 加载的全量正向指纹（已过滤 deleted=1）
     */
    public void loadPositiveFingerprints(List<PositiveFingerprintEntity> allPositiveFps) {
        if (allPositiveFps == null || allPositiveFps.isEmpty()) {
            return;
        }
        Map<Long, List<PositiveFingerprintEntity>> grouped = allPositiveFps.stream()
                .collect(Collectors.groupingBy(PositiveFingerprintEntity::riskDetailsId));

        for (Map.Entry<Long, List<PositiveFingerprintEntity>> entry : grouped.entrySet()) {
            Long riskDetailsId = entry.getKey();
            Cache<String, PositiveFingerprintEntity> cache = Caffeine.newBuilder()
                    .maximumSize(entry.getValue().size() + RESERVE_SIZE)
                    .build();

            Map<String, PositiveFingerprintEntity> map = new HashMap<>();
            for (PositiveFingerprintEntity fp : entry.getValue()) {
                map.put(fp.normalizedHashValue(), fp);
            }
            cache.putAll(map);
            positiveFpCacheMap.put(riskDetailsId, cache);
            log.info("正向指纹加载完成, riskDetailsId={}, 数量={}", riskDetailsId, map.size());
        }
    }

    /**
     * 启动时全量加载负向指纹到分组缓存。
     *
     * @param allNegativeFps 从 DB 加载的全量负向指纹（已过滤 deleted=1）
     */
    public void loadNegativeFingerprints(List<NegativeFingerprintEntity> allNegativeFps) {
        if (allNegativeFps == null || allNegativeFps.isEmpty()) {
            return;
        }
        Map<Long, List<NegativeFingerprintEntity>> grouped = allNegativeFps.stream()
                .collect(Collectors.groupingBy(NegativeFingerprintEntity::riskDetailsId));

        for (Map.Entry<Long, List<NegativeFingerprintEntity>> entry : grouped.entrySet()) {
            Long riskDetailsId = entry.getKey();
            Cache<String, NegativeFingerprintEntity> cache = Caffeine.newBuilder()
                    .maximumSize(entry.getValue().size() + RESERVE_SIZE)
                    .build();

            Map<String, NegativeFingerprintEntity> map = new HashMap<>();
            for (NegativeFingerprintEntity fp : entry.getValue()) {
                map.put(fp.normalizedHashValue(), fp);
            }
            cache.putAll(map);
            negativeFpCacheMap.put(riskDetailsId, cache);
            log.info("负向指纹加载完成, riskDetailsId={}, 数量={}", riskDetailsId, map.size());
        }
    }

    // ==================== 运行时匹配 ====================

    /**
     * 在指定分类的正向指纹中查找。
     *
     * @param normalizedHash 归一化后的 SHA-256 Hash
     * @param riskDetailsId  风险小类标签ID
     * @return 命中的正向指纹；未命中返回 Optional.empty()
     */
    public Optional<PositiveFingerprintEntity> matchPositive(String normalizedHash, Long riskDetailsId) {
        Cache<String, PositiveFingerprintEntity> cache = positiveFpCacheMap.get(riskDetailsId);
        if (cache == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.getIfPresent(normalizedHash));
    }

    /**
     * 在指定分类的负向指纹中查找。
     *
     * @param normalizedHash 归一化后的 SHA-256 Hash
     * @param riskDetailsId  风险小类标签ID
     * @return 命中的负向指纹；未命中返回 Optional.empty()
     */
    public Optional<NegativeFingerprintEntity> matchNegative(String normalizedHash, Long riskDetailsId) {
        Cache<String, NegativeFingerprintEntity> cache = negativeFpCacheMap.get(riskDetailsId);
        if (cache == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(cache.getIfPresent(normalizedHash));
    }

    // ==================== 热更新接口 ====================

    /** 向指定分类的正向指纹缓存写入/更新一条。 */
    public void putPositiveFingerprint(Long riskDetailsId, PositiveFingerprintEntity entity) {
        positiveFpCacheMap
                .computeIfAbsent(riskDetailsId, k -> Caffeine.newBuilder()
                        .maximumSize(DEFAULT_CACHE_MAX_SIZE).build())
                .put(entity.normalizedHashValue(), entity);
    }

    /** 向指定分类的负向指纹缓存写入/更新一条。 */
    public void putNegativeFingerprint(Long riskDetailsId, NegativeFingerprintEntity entity) {
        negativeFpCacheMap
                .computeIfAbsent(riskDetailsId, k -> Caffeine.newBuilder()
                        .maximumSize(DEFAULT_CACHE_MAX_SIZE).build())
                .put(entity.normalizedHashValue(), entity);
    }

    /** 从指定分类移除一条正向指纹。 */
    public void invalidatePositive(Long riskDetailsId, String normalizedHash) {
        Cache<String, PositiveFingerprintEntity> cache = positiveFpCacheMap.get(riskDetailsId);
        if (cache != null) {
            cache.invalidate(normalizedHash);
        }
    }

    /** 从指定分类移除一条负向指纹。 */
    public void invalidateNegative(Long riskDetailsId, String normalizedHash) {
        Cache<String, NegativeFingerprintEntity> cache = negativeFpCacheMap.get(riskDetailsId);
        if (cache != null) {
            cache.invalidate(normalizedHash);
        }
    }
}
