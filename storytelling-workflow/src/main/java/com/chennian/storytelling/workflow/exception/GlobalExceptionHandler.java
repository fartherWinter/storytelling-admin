package com.chennian.storytelling.workflow.exception;

import com.chennian.storytelling.workflow.dto.WorkflowResponseDTO;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 全局异常处理器
 *
 * @author chennian
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(WorkflowException.ResourceNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public WorkflowResponseDTO handleResourceNotFound(WorkflowException.ResourceNotFoundException e) {
        return WorkflowResponseDTO.error(e.getErrorCode(), e.getErrorMessage());
    }

    @ExceptionHandler(WorkflowException.PermissionException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public WorkflowResponseDTO handlePermissionException(WorkflowException.PermissionException e) {
        return WorkflowResponseDTO.error(e.getErrorCode(), e.getErrorMessage());
    }

    @ExceptionHandler(UnsupportedOperationException.class)
    @ResponseStatus(HttpStatus.NOT_IMPLEMENTED)
    public WorkflowResponseDTO handleUnsupportedOperation(UnsupportedOperationException e) {
        return WorkflowResponseDTO.error("NOT_IMPLEMENTED", e.getMessage());
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class, MissingServletRequestPartException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleInvalidRequest(Exception e) {
        return WorkflowResponseDTO.error("INVALID_REQUEST", "Invalid or missing request parameters");
    }

    /**
     * 工作流异常处理
     */
    @ExceptionHandler(WorkflowException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleWorkflowException(WorkflowException e, HttpServletRequest request) {
        log.error("工作流异常: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error(e.getErrorCode(), e.getErrorMessage());
    }

    /**
     * Flowable引擎异常处理
     */
    @ExceptionHandler(FlowableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleFlowableException(FlowableException e, HttpServletRequest request) {
        log.error("Flowable引擎异常: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error("FLOWABLE_ERROR", "工作流引擎异常: " + e.getMessage());
    }

    /**
     * Flowable对象不存在异常处理
     */
    @ExceptionHandler(FlowableObjectNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public WorkflowResponseDTO handleFlowableObjectNotFoundException(FlowableObjectNotFoundException e, HttpServletRequest request) {
        log.error("Flowable对象不存在: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error("OBJECT_NOT_FOUND", "对象不存在: " + e.getMessage());
    }

    /**
     * 参数验证异常处理
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleMethodArgumentNotValidException(MethodArgumentNotValidException e, HttpServletRequest request) {
        log.error("参数验证异常, 请求路径: {}", request.getRequestURI(), e);
        
        StringBuilder errorMsg = new StringBuilder("参数验证失败: ");
        List<FieldError> fieldErrors = e.getBindingResult().getFieldErrors();
        for (int i = 0; i < fieldErrors.size(); i++) {
            FieldError fieldError = fieldErrors.get(i);
            errorMsg.append(fieldError.getField()).append(" ").append(fieldError.getDefaultMessage());
            if (i < fieldErrors.size() - 1) {
                errorMsg.append(", ");
            }
        }
        
        return WorkflowResponseDTO.error("VALIDATION_ERROR", errorMsg.toString());
    }

    /**
     * 绑定异常处理
     */
    @ExceptionHandler(BindException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleBindException(BindException e, HttpServletRequest request) {
        log.error("绑定异常, 请求路径: {}", request.getRequestURI(), e);
        
        StringBuilder errorMsg = new StringBuilder("参数绑定失败: ");
        List<FieldError> fieldErrors = e.getBindingResult().getFieldErrors();
        for (int i = 0; i < fieldErrors.size(); i++) {
            FieldError fieldError = fieldErrors.get(i);
            errorMsg.append(fieldError.getField()).append(" ").append(fieldError.getDefaultMessage());
            if (i < fieldErrors.size() - 1) {
                errorMsg.append(", ");
            }
        }
        
        return WorkflowResponseDTO.error("BIND_ERROR", errorMsg.toString());
    }

    /**
     * 文件上传大小超限异常处理
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e, HttpServletRequest request) {
        log.error("文件上传大小超限, 请求路径: {}", request.getRequestURI(), e);
        return WorkflowResponseDTO.error("FILE_SIZE_EXCEEDED", "文件上传大小超出限制");
    }

    /**
     * 非法参数异常处理
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public WorkflowResponseDTO handleIllegalArgumentException(IllegalArgumentException e, HttpServletRequest request) {
        log.error("非法参数异常: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error("ILLEGAL_ARGUMENT", "参数错误: " + e.getMessage());
    }

    /**
     * 空指针异常处理
     */
    @ExceptionHandler(NullPointerException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public WorkflowResponseDTO handleNullPointerException(NullPointerException e, HttpServletRequest request) {
        log.error("空指针异常, 请求路径: {}", request.getRequestURI(), e);
        return WorkflowResponseDTO.error("NULL_POINTER", "系统内部错误");
    }

    /**
     * 运行时异常处理
     */
    @ExceptionHandler(RuntimeException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public WorkflowResponseDTO handleRuntimeException(RuntimeException e, HttpServletRequest request) {
        log.error("运行时异常: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error("RUNTIME_ERROR", "系统运行异常: " + e.getMessage());
    }

    /**
     * 通用异常处理
     */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public WorkflowResponseDTO handleException(Exception e, HttpServletRequest request) {
        log.error("系统异常: {}, 请求路径: {}", e.getMessage(), request.getRequestURI(), e);
        return WorkflowResponseDTO.error("SYSTEM_ERROR", "系统异常，请联系管理员");
    }

}
