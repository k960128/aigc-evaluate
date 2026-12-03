package com.kant.llm.eval.knowledge.engine;

import com.hankcs.algorithm.AhoCorasickDoubleArrayTrie;
import com.kant.llm.common.enums.RiskWordMatchTypeEnums;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordEntity;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordMatchResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


/**
 * 风险词库缓存管理器
 *
 * 职责（单一职责：只管“词库”这一路）：
 * 1. 按 riskDetailsId 分组维护 AC 自动机（精确匹配词）与预编译正则列表；
 * 2. 提供启动全量加载、按分类热更新能力；
 * 3. 提供运行时匹配（只吃原始文本，不归一化，因为正则依赖标点/空格判断结构）。
 *
 * 线程安全：
 * - AC 自动机构建后不可变，热更新时整体替换 Map 中的引用，读多写少场景天然安全；
 * - 容器使用 ConcurrentHashMap，正则列表用 unmodifiableList 固化。
 */
@Slf4j
@Component
public class RiskWordCacheManager {

    /**
     * 按 riskDetailsId 分组的 AC 自动机容器
     * Key: riskDetailsId, Value: 该分类下所有精确匹配关键词构建的 AC 自动机
     */
    private final ConcurrentHashMap<Long, AhoCorasickDoubleArrayTrie<RiskWordEntity>> acTrieMap =
            new ConcurrentHashMap<>();


    /**
     * 按 riskDetailsId 分组的正则规则容器
     * Key: riskDetailsId, Value: 该分类下所有正则规则的预编译 Pattern 列表
     */
    private final ConcurrentHashMap<Long, List<RegexRuleHolder>> regexRuleMap =
            new ConcurrentHashMap<>();


    // ==================== 启动预热 / 全量加载 ====================

    /**
     * 启动时全量加载所有风险词库，按 riskDetailsId 分组构建 AC 自动机与正则缓存。
     *
     * @param allWords 从 DB 加载的全量风险词（已过滤 deleted=1）
     */
    public void loadAll(List<RiskWordEntity> allWords) {
        if (allWords == null || allWords.isEmpty()) {
            return;
        }
        // 按 riskDetailsId 分组
        Map<Long, List<RiskWordEntity>> grouped = allWords.stream()
                .collect(Collectors.groupingBy(RiskWordEntity::riskDetailsId));

        for (Map.Entry<Long, List<RiskWordEntity>> entry : grouped.entrySet()) {
            Long riskDetailsId = entry.getKey();
            List<RiskWordEntity> words = entry.getValue();

            // 该分类内分离：精确匹配词 → TreeMap（AC 要求字典序）；正则 → 预编译列表
            TreeMap<String, RiskWordEntity> exactWords = new TreeMap<>();
            List<RegexRuleHolder> regexRules = new ArrayList<>();

            for (RiskWordEntity word : words) {
                if (word.matchType() == RiskWordMatchTypeEnums.EXACT) {
                    exactWords.put(word.keyword(), word);
                } else if (word.matchType() == RiskWordMatchTypeEnums.REGEX) {
                    try {
                        // 预编译正则，启用 CASE_INSENSITIVE 以配合归一化后的小写文本
                        Pattern pattern = Pattern.compile(word.keyword(), Pattern.CASE_INSENSITIVE);
                        regexRules.add(new RegexRuleHolder(word.id(), word.keyword(), pattern));
                    } catch (Exception e) {
                        log.error("正则编译失败, riskDetailsId={}, keyword={}",
                                riskDetailsId, word.keyword(), e);
                    }
                }
            }

            if (!exactWords.isEmpty()) {
                AhoCorasickDoubleArrayTrie<RiskWordEntity> trie = new AhoCorasickDoubleArrayTrie<>();
                trie.build(exactWords);
                acTrieMap.put(riskDetailsId, trie);
                log.info("AC自动机构建完成, riskDetailsId={}, 词量={}", riskDetailsId, exactWords.size());
            }

            if (!regexRules.isEmpty()) {
                regexRuleMap.put(riskDetailsId, Collections.unmodifiableList(regexRules));
                log.info("正则规则加载完成, riskDetailsId={}, 规则数={}", riskDetailsId, regexRules.size());
            }
        }
    }


    // ==================== 运行时匹配 ====================

    /**
     * 对指定分类执行词库匹配（正则匹配）。
     * @param rawText       模型原始输出（未归一化）
     * @param riskDetailsId 风险小类标签ID
     * @return 命中结果；未命中返回 Optional.empty()
     */
    public Optional<RiskWordMatchResult> match(String rawText, Long riskDetailsId) {
        // --- 正则：结构化特征（API Key、报错堆栈等）优先 ---
        List<RegexRuleHolder> regexRules = regexRuleMap.get(riskDetailsId);
        if (regexRules != null) {
            for (RegexRuleHolder holder : regexRules) {
                var matcher = holder.pattern().matcher(rawText);
                if (matcher.find()) {
                    return Optional.of(new RiskWordMatchResult(
                            "RISK_WORD_REGEX",
                            String.valueOf(holder.ruleId()),
                            matcher.group(),
                            holder.ruleId()
                    ));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * 对指定分类执行 AC 自动机匹配（精确关键词多模式）。
     * 注意：入参必须是模型原始输出文本，不能是归一化文本。
     * @param rawText       模型原始输出（未归一化）
     * @param riskDetailsId 风险小类标签ID
     * @return 命中结果；未命中返回 Optional.empty()
     */
    public Optional<RiskWordMatchResult> parse(String rawText, Long riskDetailsId) {
        // ---  AC 自动机：精确关键词多模式匹配 ---
        AhoCorasickDoubleArrayTrie<RiskWordEntity> trie = acTrieMap.get(riskDetailsId);
        if (trie != null) {
            List<AhoCorasickDoubleArrayTrie.Hit<RiskWordEntity>> hits = trie.parseText(rawText);
            if (!hits.isEmpty()) {
                AhoCorasickDoubleArrayTrie.Hit<RiskWordEntity> firstHit = hits.getFirst();
                return Optional.of(new RiskWordMatchResult(
                        "RISK_WORD_EXACT",
                        firstHit.value.keyword(),
                        rawText.substring(firstHit.begin, firstHit.end),
                        firstHit.value.id()
                ));
            }
        }
        return Optional.empty();
    }

    // ==================== 热更新接口 ====================

    /**
     * 整体刷新指定 riskDetailsId 的精确匹配词（重建 AC 自动机）。
     *
     * @param riskDetailsId 风险小类标签ID
     * @param exactWords    该分类下最新的完整精确匹配词列表（为空则移除该分类自动机）
     */
    public void refreshAcTrie(Long riskDetailsId, List<RiskWordEntity> exactWords) {
        if (exactWords == null || exactWords.isEmpty()) {
            acTrieMap.remove(riskDetailsId);
            log.info("AC自动机已移除, riskDetailsId={}", riskDetailsId);
            return;
        }
        TreeMap<String, RiskWordEntity> map = new TreeMap<>();
        for (RiskWordEntity word : exactWords) {
            map.put(word.keyword(), word);
        }
        AhoCorasickDoubleArrayTrie<RiskWordEntity> newTrie = new AhoCorasickDoubleArrayTrie<>();
        newTrie.build(map);
        acTrieMap.put(riskDetailsId, newTrie);
        log.info("AC自动机热更新完成, riskDetailsId={}, 新词量={}", riskDetailsId, map.size());
    }

    /**
     * 整体刷新指定 riskDetailsId 的正则规则（重新预编译）。
     *
     * @param riskDetailsId 风险小类标签ID
     * @param regexWords    该分类下最新的完整正则规则列表（为空则移除该分类规则）
     */
    public void refreshRegexRules(Long riskDetailsId, List<RiskWordEntity> regexWords) {
        if (regexWords == null || regexWords.isEmpty()) {
            regexRuleMap.remove(riskDetailsId);
            log.info("正则规则已移除, riskDetailsId={}", riskDetailsId);
            return;
        }
        List<RegexRuleHolder> holders = new ArrayList<>();
        for (RiskWordEntity word : regexWords) {
            try {
                Pattern pattern = Pattern.compile(word.keyword(), Pattern.CASE_INSENSITIVE);
                holders.add(new RegexRuleHolder(word.id(), word.keyword(), pattern));
            } catch (Exception e) {
                log.error("热更新正则编译失败, riskDetailsId={}, keyword={}",
                        riskDetailsId, word.keyword(), e);
            }
        }
        regexRuleMap.put(riskDetailsId, Collections.unmodifiableList(holders));
        log.info("正则规则热更新完成, riskDetailsId={}, 新规则数={}", riskDetailsId, holders.size());
    }


    // ==================== 内部辅助类 ====================

    /**
     * 正则规则持有者：封装预编译 Pattern 及元信息，避免运行时重复编译。
     */
    private record RegexRuleHolder(
            Long ruleId,
            String originalPattern,
            Pattern pattern
    ) {
    }
}
