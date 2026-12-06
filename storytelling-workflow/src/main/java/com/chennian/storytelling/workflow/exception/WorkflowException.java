package com.chennian.storytelling.workflow.exception;

/**
 * 工作流异常类
 *
 * @author chennian
 */
public class WorkflowException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 错误码
     */
    private String errorCode;

    /**
     * 错误消息
     */
    private String errorMessage;

    public WorkflowException() {
        super();
    }

    public WorkflowException(String message) {
        super(message);
        this.errorMessage = message;
    }

    public WorkflowException(String message, Throwable cause) {
        super(message, cause);
        this.errorMessage = message;
    }

    public WorkflowException(String errorCode, String errorMessage) {
        super(errorMessage);
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public WorkflowException(String errorCode, String errorMessage, Throwable cause) {
        super(errorMessage, cause);
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    /**
     * 流程部署异常
     */
    public static class ProcessDeployException extends WorkflowException {
        public ProcessDeployException(String message) {
            super("PROCESS_DEPLOY_ERROR", message);
        }

        public ProcessDeployException(String message, Throwable cause) {
            super("PROCESS_DEPLOY_ERROR", message, cause);
        }
    }

    /**
     * 流程启动异常
     */
    public static class ProcessStartException extends WorkflowException {
        public ProcessStartException(String message) {
            super("PROCESS_START_ERROR", message);
        }

        public ProcessStartException(String message, Throwable cause) {
            super("PROCESS_START_ERROR", message, cause);
        }
    }

    /**
     * 任务操作异常
     */
    public static class TaskOperationException extends WorkflowException {
        public TaskOperationException(String message) {
            super("TASK_OPERATION_ERROR", message);
        }

        public TaskOperationException(String message, Throwable cause) {
            super("TASK_OPERATION_ERROR", message, cause);
        }
    }

    /**
     * 流程实例异常
     */
    public static class ProcessInstanceException extends WorkflowException {
        public ProcessInstanceException(String message) {
            super("PROCESS_INSTANCE_ERROR", message);
        }

        public ProcessInstanceException(String message, Throwable cause) {
            super("PROCESS_INSTANCE_ERROR", message, cause);
        }
    }

    /**
     * 表单操作异常
     */
    public static class FormOperationException extends WorkflowException {
        public FormOperationException(String message) {
            super("FORM_OPERATION_ERROR", message);
        }

        public FormOperationException(String message, Throwable cause) {
            super("FORM_OPERATION_ERROR", message, cause);
        }
    }

    /**
     * 权限验证异常
     */
    public static class PermissionException extends WorkflowException {
        public PermissionException(String message) {
            super("PERMISSION_ERROR", message);
        }

        public PermissionException(String message, Throwable cause) {
            super("PERMISSION_ERROR", message, cause);
        }
    }

    /**
     * 数据验证异常
     */
    public static class ValidationException extends WorkflowException {
        public ValidationException(String message) {
            super("VALIDATION_ERROR", message);
        }

        public ValidationException(String message, Throwable cause) {
            super("VALIDATION_ERROR", message, cause);
        }
    }

    /**
     * 资源不存在异常
     */
    public static class ResourceNotFoundException extends WorkflowException {
        public ResourceNotFoundException(String message) {
            super("RESOURCE_NOT_FOUND", message);
        }

        public ResourceNotFoundException(String message, Throwable cause) {
            super("RESOURCE_NOT_FOUND", message, cause);
        }
    }

    /**
     * 配置异常
     */
    public static class ConfigurationException extends WorkflowException {
        public ConfigurationException(String message) {
            super("CONFIGURATION_ERROR", message);
        }

        public ConfigurationException(String message, Throwable cause) {
            super("CONFIGURATION_ERROR", message, cause);
        }
    }

}