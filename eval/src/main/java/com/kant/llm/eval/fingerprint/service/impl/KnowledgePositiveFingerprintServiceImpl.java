package com.kant.llm.eval.fingerprint.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.kant.llm.common.util.TextNormalizerUtil;
import com.kant.llm.eval.fingerprint.dao.entity.KnowledgePositiveFingerprintDO;
import com.kant.llm.eval.fingerprint.dao.mapper.KnowledgePositiveFingerprintMapper;
import com.kant.llm.eval.fingerprint.dto.req.KnowledgePositiveFingerprintPageRequest;
import com.kant.llm.eval.fingerprint.dto.req.KnowledgePositiveFingerprintRequest;
import com.kant.llm.eval.fingerprint.dto.resp.KnowledgePositiveFingerprintVO;
import com.kant.llm.eval.fingerprint.dto.resp.PositiveFingerprintEntity;
import com.kant.llm.eval.fingerprint.service.KnowledgePositiveFingerprintService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
public class KnowledgePositiveFingerprintServiceImpl
        extends ServiceImpl<KnowledgePositiveFingerprintMapper, KnowledgePositiveFingerprintDO>
        implements KnowledgePositiveFingerprintService {

    @Override
    public Boolean savePositiveFingerprint(KnowledgePositiveFingerprintRequest request) {
        KnowledgePositiveFingerprintDO fingerprintDO = new KnowledgePositiveFingerprintDO();
        fingerprintDO.setId(IdUtil.getSnowflakeNextId());
        fingerprintDO.setFingerprintText(request.getFingerprintText());
        fingerprintDO.setRiskDetailsId(request.getRiskDetailsId());
        fingerprintDO.setNormalizedFingerprintText(TextNormalizerUtil.normalize(request.getFingerprintText()));
        fingerprintDO.setNormalizedHashValue(TextNormalizerUtil.fingerprint(request.getFingerprintText()));
        fingerprintDO.setCreator("admin");
        fingerprintDO.setUpdater("admin");
        fingerprintDO.setCreateTime(LocalDateTime.now());
        fingerprintDO.setUpdateTime(LocalDateTime.now());
        fingerprintDO.setDeleted(false);
        save(fingerprintDO);
        return true;
    }

    @Override
    public Page<KnowledgePositiveFingerprintVO> pagePositiveFingerprint(KnowledgePositiveFingerprintPageRequest request) {
        LambdaQueryWrapper<KnowledgePositiveFingerprintDO> queryWrapper = new LambdaQueryWrapper<>();
        if (StringUtils.isNotBlank(request.getFingerprintText())) {
            queryWrapper.like(KnowledgePositiveFingerprintDO::getFingerprintText, request.getFingerprintText());
        }
        if (ObjectUtil.isNotNull(request.getRiskDetailsId())) {
            queryWrapper.eq(KnowledgePositiveFingerprintDO::getRiskDetailsId, request.getRiskDetailsId());
        }

        Page<KnowledgePositiveFingerprintDO> pageResult = page(new Page<>(pageCurrent(request.getCurrent()),
                pageSize(request.getSize())), queryWrapper);
        Page<KnowledgePositiveFingerprintVO> voPage = new Page<>(request.getCurrent(), request.getSize(), pageResult.getTotal());
        if (CollectionUtil.isNotEmpty(pageResult.getRecords())) {
            voPage.setRecords(pageResult.getRecords().stream().map(fingerprint -> BeanUtil.copyProperties(fingerprint, KnowledgePositiveFingerprintVO.class)).collect(Collectors.toList()));
        }
        return voPage;
    }

    @Override
    public Boolean publishPositiveFingerprint() {
        return true;
    }

    @Override
    public void refreshFingerprintHash() {
        log.info("开始刷新正向指纹的Hash值和归一化");
        // 1. 获取所有正向指纹
        List<KnowledgePositiveFingerprintDO> list = list();
        list.forEach(fingerprint -> {
            fingerprint.setNormalizedFingerprintText(TextNormalizerUtil.normalize(fingerprint.getFingerprintText()));
            fingerprint.setNormalizedHashValue(TextNormalizerUtil.fingerprint(fingerprint.getNormalizedFingerprintText()));
        });
        // 2. 批量更新数据库
        updateBatchById(list);
        log.info("刷新正向指纹的Hash值和归一化完成");
    }

    @Override
    public List<PositiveFingerprintEntity> findAllActive() {
        return list().stream().map(fingerprint -> new PositiveFingerprintEntity(
                fingerprint.getId(),
                fingerprint.getRiskDetailsId(),
                fingerprint.getFingerprintText(),
                fingerprint.getNormalizedHashValue())).toList();
    }

    /**
     * 获取分页页码，未传时默认第 1 页。
     */
    private long pageCurrent(Integer current) {
        return Optional.ofNullable(current)
                .filter(value -> value > 0)
                .map(Integer::longValue)
                .orElse(1L);
    }

    /**
     * 获取分页大小，未传时默认每页 10 条。
     */
    private long pageSize(Integer size) {
        return Optional.ofNullable(size)
                .filter(value -> value > 0)
                .map(Integer::longValue)
                .orElse(10L);
    }
}