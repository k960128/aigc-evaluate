package com.kant.llm.eval.knowledge.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.kant.llm.eval.knowledge.dao.entity.KnowledgeRiskWordDO;
import com.kant.llm.eval.knowledge.dto.resp.RiskWordEntity;

import java.util.List;

public interface KnowledgeRiskWordService extends IService<KnowledgeRiskWordDO> {
    /**
     * 查询所有未删除的风险词库
     *
     * @return 所有未删除的风险词库
     */
    List<RiskWordEntity> findAllActive();
}
