package com.kant.llm.eval.knowledge.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.kant.llm.common.enums.RiskWordMatchTypeEnums;
import com.kant.llm.eval.knowledge.dao.entity.KnowledgeRiskWordDO;
import com.kant.llm.eval.knowledge.dao.mapper.KnowledgeRiskWordMapper;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordEntity;
import com.kant.llm.eval.knowledge.service.KnowledgeRiskWordService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class KnowledgeRiskWordServiceImpl
        extends ServiceImpl<KnowledgeRiskWordMapper, KnowledgeRiskWordDO>
        implements KnowledgeRiskWordService {

    @Override
    public List<RiskWordEntity> findAllActive() {
        List<KnowledgeRiskWordDO> list = list();
        if (list == null || list.isEmpty()) return null;
        return list.stream().map(domain -> new RiskWordEntity(
                domain.getId(),
                domain.getRiskDetailsId(),
                domain.getKeyword(),
                RiskWordMatchTypeEnums.fromCode(domain.getMatchType())
        )).toList();
    }
}
