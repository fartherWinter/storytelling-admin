package com.chennian.storytelling.workflow.config;

import org.flowable.common.engine.impl.history.HistoryLevel;
import org.flowable.engine.*;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;

/**
 * Flowable工作流引擎配置类
 *
 * @author chennian
 */
@Configuration
public class FlowableConfig {

    @Value("${workflow.diagram.activity-font-name:宋体}")
    private String activityFontName;

    @Value("${workflow.diagram.label-font-name:宋体}")
    private String labelFontName;

    @Value("${workflow.diagram.annotation-font-name:宋体}")
    private String annotationFontName;

    @Value("${flowable.database-schema-update:false}")
    private String databaseSchemaUpdate;

    @Value("${flowable.async-executor-activate:false}")
    private boolean asyncExecutorActivate;

    /**
     * 配置流程引擎
     */
    @Bean
    public SpringProcessEngineConfiguration processEngineConfiguration(DataSource dataSource,
                                                                       PlatformTransactionManager transactionManager) {
        SpringProcessEngineConfiguration engineConfiguration = new SpringProcessEngineConfiguration();
        engineConfiguration.setDataSource(dataSource);
        engineConfiguration.setTransactionManager(transactionManager);
        engineConfiguration.setDatabaseSchemaUpdate(databaseSchemaUpdate);
        engineConfiguration.setActivityFontName(activityFontName);
        engineConfiguration.setLabelFontName(labelFontName);
        engineConfiguration.setAnnotationFontName(annotationFontName);
        engineConfiguration.setAsyncExecutorActivate(asyncExecutorActivate);
        engineConfiguration.setHistoryLevel(HistoryLevel.FULL);
        engineConfiguration.setProcessDefinitionCacheLimit(10000);
        engineConfiguration.setEnableSafeBpmnXml(true);
        engineConfiguration.setEnableEventDispatcher(true);
        return engineConfiguration;
    }

    /**
     * 流程引擎Bean
     */
    @Bean
    public ProcessEngine processEngine(SpringProcessEngineConfiguration configuration) {
        return configuration.buildProcessEngine();
    }

    /**
     * 流程仓库服务
     */
    @Bean
    public RepositoryService repositoryService(ProcessEngine processEngine) {
        return processEngine.getRepositoryService();
    }

    /**
     * 流程运行时服务
     */
    @Bean
    public RuntimeService runtimeService(ProcessEngine processEngine) {
        return processEngine.getRuntimeService();
    }

    /**
     * 流程历史服务
     */
    @Bean
    public HistoryService historyService(ProcessEngine processEngine) {
        return processEngine.getHistoryService();
    }

    /**
     * 流程任务服务
     */
    @Bean
    public TaskService taskService(ProcessEngine processEngine) {
        return processEngine.getTaskService();
    }

    /**
     * 流程管理服务
     */
    @Bean
    public ManagementService managementService(ProcessEngine processEngine) {
        return processEngine.getManagementService();
    }

    /**
     * 流程身份服务
     */
    @Bean
    public IdentityService identityService(ProcessEngine processEngine) {
        return processEngine.getIdentityService();
    }

    /**
     * 流程表单服务
     */
    @Bean
    public FormService formService(ProcessEngine processEngine) {
        return processEngine.getFormService();
    }

}
