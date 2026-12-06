package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.mall.MallAiKnowledgeBase;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * AI客服知识库Mapper接口
 *
 * @author chennian
 * @date 2024-01-01
 */
@Mapper
public interface MallAiKnowledgeBaseMapper extends BaseMapper<MallAiKnowledgeBase> {

    /**
     * 根据关键词搜索知识库
     *
     * @param keywords 关键词
     * @param category 分类
     * @param limit 限制数量
     * @return 知识库列表
     */
    @Select("SELECT * FROM mall_ai_knowledge_base WHERE status = 'ACTIVE' AND (question_title LIKE CONCAT('%', #{keywords}, '%') OR question_keywords LIKE CONCAT('%', #{keywords}, '%')) AND (#{category} IS NULL OR question_category = #{category}) ORDER BY priority DESC, match_accuracy DESC LIMIT #{limit}")
    List<MallAiKnowledgeBase> searchByKeywords(@Param("keywords") String keywords, @Param("category") String category, @Param("limit") Integer limit);

    /**
     * 根据分类获取知识库
     *
     * @param category 分类
     * @param limit 限制数量
     * @return 知识库列表
     */
    @Select("SELECT * FROM mall_ai_knowledge_base WHERE question_category = #{category} AND status = 'ACTIVE' ORDER BY priority DESC, usage_count DESC LIMIT #{limit}")
    List<MallAiKnowledgeBase> getByCategory(@Param("category") String category, @Param("limit") Integer limit);

    /**
     * 获取热门问题
     *
     * @param limit 限制数量
     * @return 知识库列表
     */
    @Select("SELECT * FROM mall_ai_knowledge_base WHERE status = 'ACTIVE' ORDER BY usage_count DESC, priority DESC LIMIT #{limit}")
    List<MallAiKnowledgeBase> getPopularQuestions(@Param("limit") Integer limit);

    /**
     * 更新使用次数
     *
     * @param knowledgeId 知识库ID
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_knowledge_base SET usage_count = usage_count + 1, update_time = NOW() WHERE knowledge_id = #{knowledgeId}")
    int incrementUsageCount(@Param("knowledgeId") Long knowledgeId);

    /**
     * 更新匹配准确率
     *
     * @param knowledgeId 知识库ID
     * @param accuracy 准确率
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_knowledge_base SET match_accuracy = #{accuracy}, update_time = NOW() WHERE knowledge_id = #{knowledgeId}")
    int updateMatchAccuracy(@Param("knowledgeId") Long knowledgeId, @Param("accuracy") Double accuracy);

    /**
     * 获取所有分类
     *
     * @return 分类列表
     */
    @Select("SELECT DISTINCT question_category FROM mall_ai_knowledge_base WHERE status = 'ACTIVE' ORDER BY question_category")
    List<String> getAllCategories();

    /**
     * 根据分类统计数量
     *
     * @return 统计结果
     */
    @Select("SELECT question_category, COUNT(*) as count FROM mall_ai_knowledge_base WHERE status = 'ACTIVE' GROUP BY question_category ORDER BY count DESC")
    List<Object> getCategoryStatistics();

    /**
     * 获取使用频率统计
     *
     * @param limit 限制数量
     * @return 统计结果
     */
    @Select("SELECT knowledge_id, question_title, usage_count, match_accuracy FROM mall_ai_knowledge_base WHERE status = 'ACTIVE' ORDER BY usage_count DESC LIMIT #{limit}")
    List<Object> getUsageStatistics(@Param("limit") Integer limit);

    /**
     * 模糊搜索问题标题
     *
     * @param title 标题关键词
     * @param limit 限制数量
     * @return 知识库列表
     */
    @Select("SELECT * FROM mall_ai_knowledge_base WHERE question_title LIKE CONCAT('%', #{title}, '%') AND status = 'ACTIVE' ORDER BY priority DESC, match_accuracy DESC LIMIT #{limit}")
    List<MallAiKnowledgeBase> searchByTitle(@Param("title") String title, @Param("limit") Integer limit);
}