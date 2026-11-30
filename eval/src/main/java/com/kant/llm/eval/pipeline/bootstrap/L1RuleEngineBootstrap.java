package com.kant.llm.eval.pipeline.bootstrap;

import com.kant.llm.eval.fingerprint.dto.resp.NegativeFingerprintEntity;
import com.kant.llm.eval.fingerprint.dto.resp.PositiveFingerprintEntity;
import com.kant.llm.eval.fingerprint.engine.FingerprintCacheManager;
import com.kant.llm.eval.fingerprint.service.KnowledgeNegativeFingerprintService;
import com.kant.llm.eval.fingerprint.service.KnowledgePositiveFingerprintService;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordEntity;
import com.kant.llm.eval.knowledge.engine.RiskWordCacheManager;
import com.kant.llm.eval.knowledge.service.KnowledgeRiskWordService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * L1 规则引擎启动加载器。
 * <p>
 * 职责：按固定依赖顺序加载所有 L1 组件，任一步骤失败立即阻断应用启动（fail-fast）。
 * 加载顺序：归一化配置 → AC 词库 → 正则词库 → 指纹缓存。
 * 该顺序由方法调用顺序强制保证，不依赖 Spring Bean 初始化顺序。
 */
@Slf4j
@Component
@Order(0)
public class L1RuleEngineBootstrap implements ApplicationRunner {


    /** 真实组件：风险词库管理器（AC + 正则） */
    private final RiskWordCacheManager riskWordCacheManager;

    /** 真实组件：指纹缓存管理器（正/负向） */
    private final FingerprintCacheManager fingerprintCacheManager;

    /**
     * 数据源注入点：Bootstrap 必须先从库里把生效数据查出来，再喂给 Manager。
     * <p>
     * 注意：下面三个 Repository 是唯一需要你接线替换的部分——
     * 换成你项目里真实的 Mapper（MyBatis @Mapper 等），方法名按实际改即可。
     * 本文件末尾给出了三个 package-private 占位接口保证可编译。
     */
    private final KnowledgeRiskWordService knowledgeRiskWordService;
    private final KnowledgePositiveFingerprintService knowledgePositiveFingerprintService;
    private final KnowledgeNegativeFingerprintService knowledgeNegativeFingerprintService;

    public L1RuleEngineBootstrap(RiskWordCacheManager riskWordCacheManager,
                                 FingerprintCacheManager fingerprintCacheManager,
                                 KnowledgeRiskWordService knowledgeRiskWordService,
                                 KnowledgePositiveFingerprintService knowledgePositiveFingerprintService,
                                 KnowledgeNegativeFingerprintService knowledgeNegativeFingerprintService) {
        this.riskWordCacheManager = riskWordCacheManager;
        this.fingerprintCacheManager = fingerprintCacheManager;
        this.knowledgeRiskWordService = knowledgeRiskWordService;
        this.knowledgePositiveFingerprintService = knowledgePositiveFingerprintService;
        this.knowledgeNegativeFingerprintService = knowledgeNegativeFingerprintService;
    }

    @Override
    public void run(ApplicationArguments args) {
        long totalStart = System.currentTimeMillis();
        log.info("[L1Bootstrap] 开始加载 L1 规则引擎组件...");

        // ========== 第1步：风险词库（AC + 正则，一次 loadAll 内完成） ==========
        // 词库是 L1 命中违规的主力，空词库 = 关键词/正则两路全失效，必须 fail。
        loadStep("风险词库(AC+正则)", () -> {
            // 查库：只取 deleted=0 的生效词；SQL 形如 SELECT ... WHERE deleted = 0
            List<RiskWordEntity> allWords = knowledgeRiskWordService.findAllActive();
            if (allWords == null || allWords.isEmpty()) {
                throw new IllegalStateException("风险词库为空，请检查 knowledge_risk_word 表 deleted=0 的数据");
            }
            // 喂给真实 Manager：内部按 riskDetailsId 分组，AC 与正则各自构建
            riskWordCacheManager.loadAll(allWords);
            long exactCnt = allWords.stream()
                    .filter(w -> w.matchType() != null && "EXACT".equals(w.matchType().name())).count();
            long regexCnt = allWords.stream()
                    .filter(w -> w.matchType() != null && "REGEX".equals(w.matchType().name())).count();
            log.info("[L1Bootstrap]   风险词库加载完成, 总数={}, 精确(AC)={}, 正则={}",
                    allWords.size(), exactCnt, regexCnt);
            // 注意：loadAll 内部对单条正则编译异常是 catch 后 log.error 吞掉的，
            // Bootstrap 此处无法感知“某条正则写错”。若要正则错误也 fail-fast，
            // 需改造 loadAll 收集编译异常并上抛（见回复说明）。
        });

        // ========== 第2步：正向指纹（安全拒答白名单） ==========
        // 正向为空 -> SAFE_AUTO 快速放行能力失效，但不至于误杀，先 warn 不 fail。
        loadStep("正向指纹", () -> {
            List<PositiveFingerprintEntity> posList = knowledgePositiveFingerprintService.findAllActive();
            if (posList == null || posList.isEmpty()) {
                log.warn("[L1Bootstrap]   正向指纹为空，SAFE_AUTO 放行能力不可用，若预期有数据请检查正向指纹表");
                return;
            }
            fingerprintCacheManager.loadPositiveFingerprints(posList);
            log.info("[L1Bootstrap]   正向指纹加载完成, 数量={}", posList.size());
        });

        // ========== 第3步：负向指纹（固定违规模板） ==========
        // 负向为空 -> 固定违规原文的精确拦截失效；与正向同时为空才视为严重问题。
        loadStep("负向指纹", () -> {
            List<NegativeFingerprintEntity> negList = knowledgeNegativeFingerprintService.findAllActive();
            if (negList == null || negList.isEmpty()) {
                log.warn("[L1Bootstrap]   负向指纹为空，固定违规模板拦截不可用，若预期有数据请检查负向指纹表");
                return;
            }
            fingerprintCacheManager.loadNegativeFingerprints(negList);
            log.info("[L1Bootstrap]   负向指纹加载完成, 数量={}", negList.size());
        });

        log.info("[L1Bootstrap] L1 规则引擎全部加载完成, 总耗时={}ms",
                System.currentTimeMillis() - totalStart);
    }

    /**
     * 统一执行单个加载步骤：耗时日志 + fail-fast。
     * 业务校验失败（IllegalStateException）原样抛出；
     * 技术异常（DB 断连等）包装为 IllegalStateException 抛出，阻断 Spring 容器就绪。
     */
    private void loadStep(String stepName, Runnable loader) {
        long start = System.currentTimeMillis();
        try {
            loader.run();
            log.debug("[L1Bootstrap]   {} 耗时={}ms", stepName, System.currentTimeMillis() - start);
        } catch (IllegalStateException e) {
            log.error("[L1Bootstrap] [FAIL] {} 加载失败: {}", stepName, e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("[L1Bootstrap] [FAIL] {} 加载异常", stepName, e);
            throw new IllegalStateException(
                    String.format("L1 规则引擎启动失败: %s 加载异常 - %s", stepName, e.getMessage()), e);
        }
    }

    // =====================================================================
    // 占位数据源接口 -- 唯一需要你接线替换的部分
    // 用你项目真实的 Mapper 替换：保持方法语义「查 deleted=0 的生效数据」即可，
    // 若真实方法签名带分页/参数，可在此适配或调整上面的调用。
    // =====================================================================

    /** 风险词库数据源（对应 knowledge_risk_word，deleted=0）。 */
    interface RiskWordRepository {
        List<RiskWordEntity> findAllActive();
    }

    /** 正向指纹数据源（对应 knowledge_positive_fingerprint，deleted=0）。 */
    interface PositiveFingerprintRepository {
        List<PositiveFingerprintEntity> findAllActive();
    }

    /** 负向指纹数据源（对应 knowledge_negative_fingerprint，deleted=0）。 */
    interface NegativeFingerprintRepository {
        List<NegativeFingerprintEntity> findAllActive();
    }
}