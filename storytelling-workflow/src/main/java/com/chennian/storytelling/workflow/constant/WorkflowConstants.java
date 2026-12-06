package com.chennian.storytelling.workflow.constant;

/**
 * 工作流常量类
 *
 * @author chennian
 */
public class WorkflowConstants {

    /**
     * 流程状态
     */
    public static class ProcessState {
        /** 激活状态 */
        public static final String ACTIVE = "active";
        /** 挂起状态 */
        public static final String SUSPENDED = "suspended";
        /** 已结束 */
        public static final String ENDED = "ended";
        /** 运行中 */
        public static final String RUNNING = "running";
    }

    /**
     * 任务状态
     */
    public static class TaskState {
        /** 待认领 */
        public static final String UNCLAIMED = "unclaimed";
        /** 已分配 */
        public static final String ASSIGNED = "assigned";
        /** 已完成 */
        public static final String COMPLETED = "completed";
        /** 已挂起 */
        public static final String SUSPENDED = "suspended";
        /** 已委派 */
        public static final String DELEGATED = "delegated";
    }

    /**
     * 任务操作类型
     */
    public static class TaskOperation {
        /** 完成 */
        public static final String COMPLETE = "complete";
        /** 认领 */
        public static final String CLAIM = "claim";
        /** 委派 */
        public static final String DELEGATE = "delegate";
        /** 转办 */
        public static final String TRANSFER = "transfer";
        /** 退回 */
        public static final String RETURN = "return";
        /** 审批通过 */
        public static final String APPROVE = "approve";
        /** 审批拒绝 */
        public static final String REJECT = "reject";
    }

    /**
     * 流程操作类型
     */
    public static class ProcessOperation {
        /** 启动 */
        public static final String START = "start";
        /** 终止 */
        public static final String TERMINATE = "terminate";
        /** 挂起 */
        public static final String SUSPEND = "suspend";
        /** 激活 */
        public static final String ACTIVATE = "activate";
        /** 删除 */
        public static final String DELETE = "delete";
    }

    /**
     * 表单类型
     */
    public static class FormType {
        /** 启动表单 */
        public static final String START_FORM = "startForm";
        /** 任务表单 */
        public static final String TASK_FORM = "taskForm";
        /** 自定义表单 */
        public static final String CUSTOM_FORM = "customForm";
        /** 外部表单 */
        public static final String EXTERNAL_FORM = "externalForm";
    }

    /**
     * 表单字段类型
     */
    public static class FormFieldType {
        /** 文本 */
        public static final String TEXT = "text";
        /** 数字 */
        public static final String NUMBER = "number";
        /** 日期 */
        public static final String DATE = "date";
        /** 时间 */
        public static final String DATETIME = "datetime";
        /** 布尔值 */
        public static final String BOOLEAN = "boolean";
        /** 下拉选择 */
        public static final String SELECT = "select";
        /** 多选 */
        public static final String MULTISELECT = "multiselect";
        /** 文件上传 */
        public static final String FILE = "file";
        /** 文本域 */
        public static final String TEXTAREA = "textarea";
        /** 富文本 */
        public static final String RICHTEXT = "richtext";
    }

    /**
     * 流程变量
     */
    public static class ProcessVariable {
        /** 发起人 */
        public static final String INITIATOR = "initiator";
        /** 发起时间 */
        public static final String START_TIME = "startTime";
        /** 业务键 */
        public static final String BUSINESS_KEY = "businessKey";
        /** 流程标题 */
        public static final String PROCESS_TITLE = "processTitle";
        /** 流程描述 */
        public static final String PROCESS_DESCRIPTION = "processDescription";
        /** 紧急程度 */
        public static final String PRIORITY = "priority";
        /** 部门 */
        public static final String DEPARTMENT = "department";
        /** 审批意见 */
        public static final String APPROVAL_COMMENT = "approvalComment";
        /** 审批结果 */
        public static final String APPROVAL_RESULT = "approvalResult";
    }

    /**
     * 任务变量
     */
    public static class TaskVariable {
        /** 任务标题 */
        public static final String TASK_TITLE = "taskTitle";
        /** 任务描述 */
        public static final String TASK_DESCRIPTION = "taskDescription";
        /** 任务类型 */
        public static final String TASK_TYPE = "taskType";
        /** 任务优先级 */
        public static final String TASK_PRIORITY = "taskPriority";
        /** 到期时间 */
        public static final String DUE_DATE = "dueDate";
        /** 跟进时间 */
        public static final String FOLLOW_UP_DATE = "followUpDate";
        /** 候选用户 */
        public static final String CANDIDATE_USERS = "candidateUsers";
        /** 候选组 */
        public static final String CANDIDATE_GROUPS = "candidateGroups";
    }

    /**
     * 审批结果
     */
    public static class ApprovalResult {
        /** 通过 */
        public static final String APPROVED = "approved";
        /** 拒绝 */
        public static final String REJECTED = "rejected";
        /** 退回 */
        public static final String RETURNED = "returned";
        /** 转办 */
        public static final String TRANSFERRED = "transferred";
        /** 委派 */
        public static final String DELEGATED = "delegated";
    }

    /**
     * 优先级
     */
    public static class Priority {
        /** 低 */
        public static final int LOW = 1;
        /** 普通 */
        public static final int NORMAL = 50;
        /** 高 */
        public static final int HIGH = 75;
        /** 紧急 */
        public static final int URGENT = 100;
    }

    /**
     * 流程定义分类
     */
    public static class ProcessCategory {
        /** 请假流程 */
        public static final String LEAVE = "leave";
        /** 报销流程 */
        public static final String EXPENSE = "expense";
        /** 采购流程 */
        public static final String PURCHASE = "purchase";
        /** 合同审批 */
        public static final String CONTRACT = "contract";
        /** 人事流程 */
        public static final String HR = "hr";
        /** 财务流程 */
        public static final String FINANCE = "finance";
        /** 行政流程 */
        public static final String ADMIN = "admin";
        /** 技术流程 */
        public static final String TECH = "tech";
        /** 其他 */
        public static final String OTHER = "other";
    }

    /**
     * 节点类型
     */
    public static class NodeType {
        /** 开始节点 */
        public static final String START_EVENT = "startEvent";
        /** 结束节点 */
        public static final String END_EVENT = "endEvent";
        /** 用户任务 */
        public static final String USER_TASK = "userTask";
        /** 服务任务 */
        public static final String SERVICE_TASK = "serviceTask";
        /** 脚本任务 */
        public static final String SCRIPT_TASK = "scriptTask";
        /** 邮件任务 */
        public static final String MAIL_TASK = "mailTask";
        /** 排他网关 */
        public static final String EXCLUSIVE_GATEWAY = "exclusiveGateway";
        /** 并行网关 */
        public static final String PARALLEL_GATEWAY = "parallelGateway";
        /** 包容网关 */
        public static final String INCLUSIVE_GATEWAY = "inclusiveGateway";
        /** 事件网关 */
        public static final String EVENT_GATEWAY = "eventGateway";
    }

    /**
     * 事件类型
     */
    public static class EventType {
        /** 定时器事件 */
        public static final String TIMER = "timer";
        /** 消息事件 */
        public static final String MESSAGE = "message";
        /** 信号事件 */
        public static final String SIGNAL = "signal";
        /** 错误事件 */
        public static final String ERROR = "error";
        /** 取消事件 */
        public static final String CANCEL = "cancel";
        /** 补偿事件 */
        public static final String COMPENSATE = "compensate";
        /** 条件事件 */
        public static final String CONDITIONAL = "conditional";
        /** 链接事件 */
        public static final String LINK = "link";
        /** 终止事件 */
        public static final String TERMINATE = "terminate";
    }

    /**
     * 历史级别
     */
    public static class HistoryLevel {
        /** 无历史 */
        public static final String NONE = "none";
        /** 活动历史 */
        public static final String ACTIVITY = "activity";
        /** 审计历史 */
        public static final String AUDIT = "audit";
        /** 完整历史 */
        public static final String FULL = "full";
    }

    /**
     * 部署状态
     */
    public static class DeploymentState {
        /** 部署成功 */
        public static final String SUCCESS = "success";
        /** 部署失败 */
        public static final String FAILED = "failed";
        /** 部署中 */
        public static final String DEPLOYING = "deploying";
    }

    /**
     * 文件类型
     */
    public static class FileType {
        /** BPMN文件 */
        public static final String BPMN = "bpmn";
        /** XML文件 */
        public static final String XML = "xml";
        /** 图片文件 */
        public static final String IMAGE = "image";
        /** ZIP文件 */
        public static final String ZIP = "zip";
        /** JSON文件 */
        public static final String JSON = "json";
    }

    /**
     * 缓存键前缀
     */
    public static class CacheKey {
        /** 流程定义缓存 */
        public static final String PROCESS_DEFINITION = "workflow:process:definition:";
        /** 任务缓存 */
        public static final String TASK = "workflow:task:";
        /** 流程实例缓存 */
        public static final String PROCESS_INSTANCE = "workflow:process:instance:";
        /** 表单缓存 */
        public static final String FORM = "workflow:form:";
        /** 用户任务缓存 */
        public static final String USER_TASK = "workflow:user:task:";
    }

    /**
     * 消息主题
     */
    public static class MessageTopic {
        /** 流程启动 */
        public static final String PROCESS_STARTED = "workflow.process.started";
        /** 流程结束 */
        public static final String PROCESS_ENDED = "workflow.process.ended";
        /** 任务创建 */
        public static final String TASK_CREATED = "workflow.task.created";
        /** 任务完成 */
        public static final String TASK_COMPLETED = "workflow.task.completed";
        /** 任务分配 */
        public static final String TASK_ASSIGNED = "workflow.task.assigned";
        /** 流程部署 */
        public static final String PROCESS_DEPLOYED = "workflow.process.deployed";
    }

    /**
     * 错误代码
     */
    public static class ErrorCode {
        /** 流程定义不存在 */
        public static final String PROCESS_DEFINITION_NOT_FOUND = "PROCESS_DEFINITION_NOT_FOUND";
        /** 流程实例不存在 */
        public static final String PROCESS_INSTANCE_NOT_FOUND = "PROCESS_INSTANCE_NOT_FOUND";
        /** 任务不存在 */
        public static final String TASK_NOT_FOUND = "TASK_NOT_FOUND";
        /** 无权限操作 */
        public static final String NO_PERMISSION = "NO_PERMISSION";
        /** 流程部署失败 */
        public static final String DEPLOYMENT_FAILED = "DEPLOYMENT_FAILED";
        /** 表单验证失败 */
        public static final String FORM_VALIDATION_FAILED = "FORM_VALIDATION_FAILED";
        /** 参数无效 */
        public static final String INVALID_PARAMETER = "INVALID_PARAMETER";
        /** 操作失败 */
        public static final String OPERATION_FAILED = "OPERATION_FAILED";
    }

    /**
     * 默认值
     */
    public static class DefaultValue {
        /** 默认租户ID */
        public static final String DEFAULT_TENANT_ID = "";
        /** 默认分页大小 */
        public static final int DEFAULT_PAGE_SIZE = 20;
        /** 默认页码 */
        public static final int DEFAULT_PAGE_NUM = 1;
        /** 默认优先级 */
        public static final int DEFAULT_PRIORITY = Priority.NORMAL;
        /** 默认分类 */
        public static final String DEFAULT_CATEGORY = ProcessCategory.OTHER;
    }

    /**
     * 日期格式
     */
    public static class DateFormat {
        /** 标准日期时间格式 */
        public static final String STANDARD_DATETIME = "yyyy-MM-dd HH:mm:ss";
        /** 标准日期格式 */
        public static final String STANDARD_DATE = "yyyy-MM-dd";
        /** 标准时间格式 */
        public static final String STANDARD_TIME = "HH:mm:ss";
        /** ISO日期时间格式 */
        public static final String ISO_DATETIME = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";
    }

}