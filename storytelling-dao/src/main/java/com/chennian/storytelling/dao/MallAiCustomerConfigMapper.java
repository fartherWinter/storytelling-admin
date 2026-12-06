package com.chennian.storytelling.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.chennian.storytelling.bean.model.mall.MallAiCustomerConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * AI客服配置Mapper接口
 *
 * @author chennian
 * @date 2024-01-01
 */
@Mapper
public interface MallAiCustomerConfigMapper extends BaseMapper<MallAiCustomerConfig> {

    /**
     * 根据配置键获取配置值
     *
     * @param configKey 配置键
     * @return 配置信息
     */
    @Select("SELECT * FROM mall_ai_customer_config WHERE config_key = #{configKey} AND status = 'ACTIVE'")
    MallAiCustomerConfig getByKey(@Param("configKey") String configKey);

    /**
     * 根据配置组获取配置列表
     *
     * @param configGroup 配置组
     * @return 配置列表
     */
    @Select("SELECT * FROM mall_ai_customer_config WHERE config_group = #{configGroup} AND status = 'ACTIVE' ORDER BY sort_order ASC")
    List<MallAiCustomerConfig> getByGroup(@Param("configGroup") String configGroup);

    /**
     * 获取所有有效配置
     *
     * @return 配置列表
     */
    @Select("SELECT * FROM mall_ai_customer_config WHERE status = 'ACTIVE' ORDER BY config_group ASC, sort_order ASC")
    List<MallAiCustomerConfig> getAllActiveConfigs();

    /**
     * 更新配置值
     *
     * @param configKey 配置键
     * @param configValue 配置值
     * @param updateBy 更新人
     * @return 更新行数
     */
    @Update("UPDATE mall_ai_customer_config SET config_value = #{configValue}, update_by = #{updateBy}, update_time = NOW() WHERE config_key = #{configKey}")
    int updateConfigValue(@Param("configKey") String configKey, @Param("configValue") String configValue, @Param("updateBy") String updateBy);

    /**
     * 批量更新配置状态
     *
     * @param configIds 配置ID列表
     * @param status 状态
     * @param updateBy 更新人
     * @return 更新行数
     */
    @Update("<script>" +
            "UPDATE mall_ai_customer_config SET status = #{status}, update_by = #{updateBy}, update_time = NOW() " +
            "WHERE config_id IN " +
            "<foreach collection='configIds' item='id' open='(' separator=',' close=')'>" +
            "#{id}" +
            "</foreach>" +
            "</script>")
    int batchUpdateStatus(@Param("configIds") List<Long> configIds, @Param("status") String status, @Param("updateBy") String updateBy);

    /**
     * 获取所有配置组
     *
     * @return 配置组列表
     */
    @Select("SELECT DISTINCT config_group FROM mall_ai_customer_config WHERE status = 'ACTIVE' ORDER BY config_group")
    List<String> getAllGroups();

    /**
     * 根据配置组统计数量
     *
     * @return 统计结果
     */
    @Select("SELECT config_group, COUNT(*) as count FROM mall_ai_customer_config WHERE status = 'ACTIVE' GROUP BY config_group ORDER BY config_group")
    List<Object> getGroupStatistics();

    /**
     * 检查配置键是否存在
     *
     * @param configKey 配置键
     * @param excludeId 排除的ID（用于更新时检查）
     * @return 数量
     */
    @Select("SELECT COUNT(*) FROM mall_ai_customer_config WHERE config_key = #{configKey} AND (#{excludeId} IS NULL OR config_id != #{excludeId})")
    Integer checkKeyExists(@Param("configKey") String configKey, @Param("excludeId") Long excludeId);

    /**
     * 获取系统配置
     *
     * @return 系统配置列表
     */
    @Select("SELECT * FROM mall_ai_customer_config WHERE is_system = 1 AND status = 'ACTIVE' ORDER BY config_group ASC, sort_order ASC")
    List<MallAiCustomerConfig> getSystemConfigs();

    /**
     * 获取用户可配置项
     *
     * @return 用户配置列表
     */
    @Select("SELECT * FROM mall_ai_customer_config WHERE is_system = 0 AND status = 'ACTIVE' ORDER BY config_group ASC, sort_order ASC")
    List<MallAiCustomerConfig> getUserConfigs();
}