package com.ecommerce.data.advice;


import com.ecommerce.data.annotation.IgnoreResult;
import com.ecommerce.data.constant.ExceptionConstant;
import com.ecommerce.data.domain.result.Result;
import com.ecommerce.data.support.ErrorMessages;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.exception.PlaywrightStarterException;
import com.microsoft.playwright.PlaywrightException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindException;
import org.springframework.validation.ObjectError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * 全局异常处理器。
 */
@Slf4j
@RestControllerAdvice
@IgnoreResult
public class GlobalExceptionAdvice {

    // ==================== 请求参数校验 ====================

    /**
     * 处理请求体参数校验异常。
     *
     * @param exception 方法参数校验异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result handleMethodArgumentNotValidException(MethodArgumentNotValidException exception) {
        String message = resolveBindingMessage(exception);
        log.warn("GlobalExceptionAdvice.handleMethodArgumentNotValidException 请求体参数校验失败, uri={}, message={}",
                currentUri(),
                message);
        return Result.create(HttpStatus.BAD_REQUEST.value(), message);
    }

    /**
     * 处理表单或查询参数绑定校验异常。
     * <p>适用于非请求体方式的参数绑定，例如表单提交、查询对象绑定。</p>
     *
     * @param exception 参数绑定异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(BindException.class)
    public Result handleBindException(BindException exception) {
        String message = resolveBindingMessage(exception);
        log.warn("GlobalExceptionAdvice.handleBindException 请求参数绑定失败, uri={}, message={}",
                currentUri(),
                message);
        return Result.create(HttpStatus.BAD_REQUEST.value(), message);
    }

    /**
     * 处理方法级参数校验异常。
     * <p>适用于控制器方法上直接使用 {@code @Validated} 约束的简单参数。</p>
     *
     * @param exception 方法级参数校验异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(HandlerMethodValidationException.class)
    public Result handleHandlerMethodValidationException(HandlerMethodValidationException exception) {
        String message = exception.getAllErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(ExceptionConstant.REQUEST_PARAM_VALIDATION_FAILED);
        log.warn("GlobalExceptionAdvice.handleHandlerMethodValidationException 方法参数校验失败, uri={}, message={}",
                currentUri(),
                message);
        return Result.create(HttpStatus.BAD_REQUEST.value(), message);
    }

    /**
     * 处理约束校验异常。
     * <p>适用于 {@code @Validated} 类中 Service 方法参数违反约束的场景。</p>
     *
     * @param exception 约束校验异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(ConstraintViolationException.class)
    public Result handleConstraintViolationException(ConstraintViolationException exception) {
        String message = exception.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(ExceptionConstant.REQUEST_PARAM_VALIDATION_FAILED);
        log.warn("GlobalExceptionAdvice.handleConstraintViolationException 参数约束校验失败, uri={}, message={}",
                currentUri(),
                message);
        return Result.create(HttpStatus.BAD_REQUEST.value(), message);
    }

    /**
     * 处理非法参数异常。
     * <p>业务代码主动抛出 {@link IllegalArgumentException} 表示调用方传参不合法，
     * 因此透传其文案作为提示。</p>
     *
     * @param exception 非法参数异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(IllegalArgumentException.class)
    public Result handleIllegalArgumentException(IllegalArgumentException exception) {
        String message = StringUtils.hasText(exception.getMessage())
                ? exception.getMessage()
                : ExceptionConstant.REQUEST_PARAM_INVALID;
        log.warn("GlobalExceptionAdvice.handleIllegalArgumentException 参数异常, uri={}, message={}",
                currentUri(),
                message);
        return Result.create(HttpStatus.BAD_REQUEST.value(), message);
    }

    // ==================== 采集业务 ====================

    /**
     * 处理人机校验未完成异常。
     *
     * <p><b>为什么是 428 而不是 500</b>：这是「前置条件未满足」，不是系统故障 ——
     * 客户机浏览器里弹了滑块，等 {@code humanWaitSeconds} 秒也没人拖。用 500 会让
     * 前端把它当成服务端崩溃，重试只会再撞一次风控；428 明确告诉调用方
     * 「这次需要真人介入」，前端据此提示用户去浏览器里操作。</p>
     *
     * <p>{@code data} 里带 {@code needHuman=true} 与具体原因，前端不必解析文案。</p>
     *
     * @param exception 人机校验异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.PRECONDITION_REQUIRED)
    @ExceptionHandler(HumanChallengeException.class)
    public Result handleHumanChallengeException(HumanChallengeException exception) {
        log.warn("GlobalExceptionAdvice.handleHumanChallengeException 人机校验未完成, uri={}, reason={}",
                currentUri(),
                exception.getReason());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("needHuman", true);
        data.put("reason", exception.getReason());
        return Result.create(HttpStatus.PRECONDITION_REQUIRED.value(),
                ExceptionConstant.HUMAN_CHALLENGE_REQUIRED, data);
    }

    /**
     * 处理登录态失效异常。
     *
     * <p>被接管的浏览器是客户自己的 profile，登录态由客户维护。这里返回 401 并
     * 带 {@code needLogin=true}：前端提示「请在被接管的浏览器里登录淘宝」，
     * 而不是让客户去排查服务端。</p>
     *
     * @param exception 登录态失效异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    @ExceptionHandler(TaobaoLoginRequiredException.class)
    public Result handleTaobaoLoginRequiredException(TaobaoLoginRequiredException exception) {
        log.warn("GlobalExceptionAdvice.handleTaobaoLoginRequiredException 登录态失效, uri={}, message={}",
                currentUri(),
                exception.getMessage());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("needLogin", true);
        data.put("reason", exception.getMessage());
        return Result.create(HttpStatus.UNAUTHORIZED.value(),
                ExceptionConstant.SITE_LOGIN_REQUIRED, data);
    }

    /**
     * 处理浏览器不可用（连不上 CDP 端点、驱动起不来）。
     *
     * <p><b>为什么不交给通用 500</b>：单机版最高频的失败就是「忘了先启动浏览器」，
     * 通用 500 只回「系统内部错误」，客户和运维都得去翻日志才知道是端口没开。
     * 503 是「依赖不可用」的语义，配上明确的操作提示，一眼能对上。</p>
     *
     * <p>原始信息只取首行放进 {@code data.reason}：{@code PlaywrightException} 的消息
     * 是多行 JSON（驱动版本、日志路径），整段回给前端既难读也不必要。</p>
     *
     * @param exception 浏览器层异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ExceptionHandler({PlaywrightException.class, PlaywrightStarterException.class})
    public Result handleBrowserUnavailable(RuntimeException exception) {
        log.error("GlobalExceptionAdvice.handleBrowserUnavailable 浏览器不可用, uri={}, type={}",
                currentUri(),
                exception.getClass().getName(),
                exception);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", ErrorMessages.summarize(exception.getMessage()));
        return Result.create(HttpStatus.SERVICE_UNAVAILABLE.value(),
                ExceptionConstant.BROWSER_UNAVAILABLE, data);
    }

    /**
     * 处理缺失请求参数异常。
     *
     * @param exception 缺失请求参数异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result handleMissingServletRequestParameterException(MissingServletRequestParameterException exception) {
        log.warn("GlobalExceptionAdvice.handleMissingServletRequestParameterException 缺少请求参数, parameterName={}",
                exception.getParameterName());
        return Result.create(HttpStatus.BAD_REQUEST.value(),
                String.format(ExceptionConstant.REQUEST_PARAM_MISSING, exception.getParameterName()));
    }

    /**
     * 处理缺失请求头异常。
     *
     * @param exception 缺失请求头异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MissingRequestHeaderException.class)
    public Result handleMissingRequestHeaderException(MissingRequestHeaderException exception) {
        log.warn("GlobalExceptionAdvice.handleMissingRequestHeaderException 缺少请求头, headerName={}",
                exception.getHeaderName());
        return Result.create(HttpStatus.BAD_REQUEST.value(),
                String.format(ExceptionConstant.REQUEST_HEADER_MISSING, exception.getHeaderName()));
    }

    /**
     * 处理缺失路径变量异常。
     *
     * @param exception 缺失路径变量异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MissingPathVariableException.class)
    public Result handleMissingPathVariableException(MissingPathVariableException exception) {
        log.warn("GlobalExceptionAdvice.handleMissingPathVariableException 缺少路径变量, variableName={}",
                exception.getVariableName());
        return Result.create(HttpStatus.BAD_REQUEST.value(),
                String.format(ExceptionConstant.PATH_VARIABLE_MISSING, exception.getVariableName()));
    }

    /**
     * 处理请求绑定异常。
     * <p>作为参数绑定类异常的兜底，覆盖缺失 Cookie、缺失请求部件等场景。</p>
     *
     * @param exception 请求绑定异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(ServletRequestBindingException.class)
    public Result handleServletRequestBindingException(ServletRequestBindingException exception) {
        log.warn("GlobalExceptionAdvice.handleServletRequestBindingException 请求绑定失败, uri={}, message={}",
                currentUri(),
                exception.getMessage());
        return Result.create(HttpStatus.BAD_REQUEST.value(), ExceptionConstant.REQUEST_PARAM_BIND_FAILED);
    }

    /**
     * 处理方法参数类型不匹配异常。
     *
     * @param exception 参数类型不匹配异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public Result handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException exception) {
        log.warn("GlobalExceptionAdvice.handleMethodArgumentTypeMismatchException 参数类型错误, parameterName={}",
                exception.getName());
        return Result.create(HttpStatus.BAD_REQUEST.value(),
                String.format(ExceptionConstant.REQUEST_PARAM_TYPE_MISMATCH, exception.getName()));
    }

    /**
     * 处理通用类型转换异常。
     * <p>作为 {@link MethodArgumentTypeMismatchException} 的兜底，覆盖路径变量、请求头等
     * 非方法参数位置的类型转换失败。</p>
     *
     * @param exception 类型转换异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(TypeMismatchException.class)
    public Result handleTypeMismatchException(TypeMismatchException exception) {
        log.warn("GlobalExceptionAdvice.handleTypeMismatchException 类型转换失败, propertyName={}, requiredType={}",
                exception.getPropertyName(),
                exception.getRequiredType());
        return Result.create(HttpStatus.BAD_REQUEST.value(),
                String.format(ExceptionConstant.REQUEST_PARAM_TYPE_MISMATCH, exception.getPropertyName()));
    }

    /**
     * 处理请求体不可读异常。
     *
     * @param exception 请求体不可读异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result handleHttpMessageNotReadableException(HttpMessageNotReadableException exception) {
        log.warn("GlobalExceptionAdvice.handleHttpMessageNotReadableException 请求体不可读, uri={}, message={}",
                currentUri(),
                exception.getMessage());
        return Result.create(HttpStatus.BAD_REQUEST.value(), ExceptionConstant.REQUEST_BODY_FORMAT_INVALID);
    }

    /**
     * 处理日期时间解析异常。
     * <p>常见于请求参数或请求体中的日期格式与约定格式不一致。</p>
     *
     * @param exception 日期时间解析异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(DateTimeParseException.class)
    public Result handleDateTimeParseException(DateTimeParseException exception) {
        log.warn("GlobalExceptionAdvice.handleDateTimeParseException 日期时间解析失败, value={}, message={}",
                exception.getParsedString(),
                exception.getMessage());
        return Result.create(HttpStatus.BAD_REQUEST.value(), ExceptionConstant.DATE_TIME_FORMAT_INVALID);
    }

    /**
     * 处理元素不存在异常。
     * <p>常见于业务代码直接调用 {@code Optional#get} 或获取集合首元素。</p>
     *
     * @param exception 元素不存在异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoSuchElementException.class)
    public Result handleNoSuchElementException(NoSuchElementException exception) {
        log.warn("GlobalExceptionAdvice.handleNoSuchElementException 目标数据不存在, uri={}, message={}",
                currentUri(),
                exception.getMessage());
        return Result.create(HttpStatus.NOT_FOUND.value(), ExceptionConstant.DATA_NOT_FOUND);
    }

    // ==================== 协议与媒体类型 ====================

    /**
     * 处理请求方法不支持异常。
     *
     * @param exception 请求方法不支持异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.METHOD_NOT_ALLOWED)
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result handleHttpRequestMethodNotSupportedException(HttpRequestMethodNotSupportedException exception) {
        log.warn("GlobalExceptionAdvice.handleHttpRequestMethodNotSupportedException 请求方法不支持, method={}, uri={}",
                exception.getMethod(),
                currentUri());
        return Result.create(HttpStatus.METHOD_NOT_ALLOWED.value(),
                String.format(ExceptionConstant.REQUEST_METHOD_UNSUPPORTED, exception.getMethod()));
    }

    /**
     * 处理请求媒体类型不支持异常。
     *
     * @param exception 请求媒体类型不支持异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result handleHttpMediaTypeNotSupportedException(HttpMediaTypeNotSupportedException exception) {
        log.warn("GlobalExceptionAdvice.handleHttpMediaTypeNotSupportedException 请求媒体类型不支持, contentType={}",
                exception.getContentType());
        return Result.create(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value(),
                ExceptionConstant.REQUEST_MEDIA_TYPE_UNSUPPORTED);
    }

    /**
     * 处理响应媒体类型不可接受异常。
     * <p>客户端 {@code Accept} 头声明的类型无法被服务端满足时抛出。</p>
     *
     * @param exception 响应媒体类型不可接受异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.NOT_ACCEPTABLE)
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public Result handleHttpMediaTypeNotAcceptableException(HttpMediaTypeNotAcceptableException exception) {
        log.warn("GlobalExceptionAdvice.handleHttpMediaTypeNotAcceptableException 响应媒体类型不可接受, message={}",
                exception.getMessage());
        return Result.create(HttpStatus.NOT_ACCEPTABLE.value(), ExceptionConstant.REQUEST_MEDIA_TYPE_NOT_ACCEPTABLE);
    }

    /**
     * 处理上传文件超限异常。
     *
     * @param exception 上传文件超限异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result handleMaxUploadSizeExceededException(MaxUploadSizeExceededException exception) {
        log.warn("GlobalExceptionAdvice.handleMaxUploadSizeExceededException 上传文件超限, maxUploadSize={}, message={}",
                exception.getMaxUploadSize(),
                exception.getMessage());
        return Result.create(HttpStatus.PAYLOAD_TOO_LARGE.value(), ExceptionConstant.UPLOAD_SIZE_EXCEEDED);
    }

    /**
     * 处理文件上传请求解析异常。
     *
     * @param exception 文件上传请求解析异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(MultipartException.class)
    public Result handleMultipartException(MultipartException exception) {
        log.warn("GlobalExceptionAdvice.handleMultipartException 文件上传请求解析失败, uri={}, message={}",
                currentUri(),
                exception.getMessage());
        return Result.create(HttpStatus.BAD_REQUEST.value(), ExceptionConstant.REQUEST_MULTIPART_INVALID);
    }

    /**
     * 处理响应消息写入异常。
     * <p>通常由返回值序列化失败引起，属于服务端问题，需保留完整堆栈。</p>
     *
     * @param exception 响应消息写入异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    @ExceptionHandler(HttpMessageNotWritableException.class)
    public Result handleHttpMessageNotWritableException(HttpMessageNotWritableException exception) {
        log.error("GlobalExceptionAdvice.handleHttpMessageNotWritableException 响应数据序列化失败, uri={}, message={}",
                currentUri(),
                exception.getMessage(),
                exception);
        return Result.create(HttpStatus.INTERNAL_SERVER_ERROR.value(), ExceptionConstant.RESPONSE_DATA_WRITE_FAILED);
    }

    /**
     * 处理未找到处理器异常。
     * <p>需要开启 {@code spring.mvc.throw-exception-if-no-handler-found} 才会触发。</p>
     *
     * @param exception 未找到处理器异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoHandlerFoundException.class)
    public Result handleNoHandlerFoundException(NoHandlerFoundException exception) {
        log.warn("GlobalExceptionAdvice.handleNoHandlerFoundException 请求路径不存在, method={}, uri={}",
                exception.getHttpMethod(),
                exception.getRequestURL());
        return Result.create(HttpStatus.NOT_FOUND.value(), ExceptionConstant.REQUEST_PATH_NOT_FOUND);
    }

    /**
     * 处理静态资源未找到异常。
     * <p>Spring 6.1 起，未匹配到任何映射的请求以该异常形式抛出。</p>
     *
     * @param exception 静态资源未找到异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoResourceFoundException.class)
    public Result handleNoResourceFoundException(NoResourceFoundException exception) {
        log.warn("GlobalExceptionAdvice.handleNoResourceFoundException 请求路径不存在, uri={}", currentUri());
        return Result.create(HttpStatus.NOT_FOUND.value(), ExceptionConstant.REQUEST_PATH_NOT_FOUND);
    }

    /**
     * 处理携带状态码的框架异常。
     * <p>作为 {@code ResponseStatusException} 等自带状态语义异常的兜底，
     * 响应码沿用异常自身的状态码。</p>
     *
     * @param exception 携带状态码的框架异常
     * @return 统一响应结果
     */
    @ExceptionHandler(ErrorResponseException.class)
    public ResponseEntity<Result> handleErrorResponseException(ErrorResponseException exception) {
        int code = exception.getStatusCode().value();
        String detail = exception.getBody().getDetail();
        String message = StringUtils.hasText(detail) ? detail : ExceptionConstant.SYSTEM_INTERNAL_ERROR;
        log.warn("GlobalExceptionAdvice.handleErrorResponseException 框架状态异常, code={}, message={}", code, message);
        return ResponseEntity.status(code).body(Result.create(code, message));
    }

    // ==================== 异步与资源 ====================

    /**
     * 处理异步请求超时异常。
     *
     * @param exception 异步请求超时异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public Result handleAsyncRequestTimeoutException(AsyncRequestTimeoutException exception) {
        log.error("GlobalExceptionAdvice.handleAsyncRequestTimeoutException 异步请求处理超时, uri={}", currentUri());
        return Result.create(HttpStatus.SERVICE_UNAVAILABLE.value(), ExceptionConstant.REQUEST_PROCESSING_TIMEOUT);
    }

    /**
     * 处理客户端断开连接异常。
     * <p>客户端提前关闭连接时响应已不可写，此处仅记录日志，不再尝试输出响应体，
     * 避免二次写入产生额外异常与错误日志噪音。</p>
     *
     * @param exception 客户端断开连接异常
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsableException(AsyncRequestNotUsableException exception) {
        log.warn("GlobalExceptionAdvice.handleAsyncRequestNotUsableException 客户端连接已断开, uri={}, message={}",
                currentUri(),
                exception.getMessage());
    }

    /**
     * 处理线程池拒绝执行异常。
     * <p>线程池队列已满时抛出，属于系统过载，提示客户端稍后重试。</p>
     *
     * @param exception 线程池拒绝执行异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ExceptionHandler(RejectedExecutionException.class)
    public Result handleRejectedExecutionException(RejectedExecutionException exception) {
        log.error("GlobalExceptionAdvice.handleRejectedExecutionException 线程池拒绝执行, uri={}, message={}",
                currentUri(),
                exception.getMessage(),
                exception);
        return Result.create(HttpStatus.SERVICE_UNAVAILABLE.value(), ExceptionConstant.SYSTEM_BUSY);
    }

    /**
     * 处理超时异常。
     * <p>覆盖并发包下的 {@link TimeoutException}，常见于异步任务与外部服务调用的超时等待。</p>
     *
     * @param exception 超时异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    @ExceptionHandler(TimeoutException.class)
    public Result handleTimeoutException(TimeoutException exception) {
        log.error("GlobalExceptionAdvice.handleTimeoutException 请求处理超时, uri={}, message={}",
                currentUri(),
                exception.getMessage(),
                exception);
        return Result.create(HttpStatus.SERVICE_UNAVAILABLE.value(), ExceptionConstant.REQUEST_PROCESSING_TIMEOUT);
    }

    // ==================== 兜底处理 ====================

    /**
     * 处理未显式声明的其余异常。
     * <p>作为全局最后一道兜底，确保任何未预期异常都以统一格式返回，
     * 同时保留完整堆栈用于问题定位。</p>
     *
     * @param exception 未预期异常
     * @return 统一响应结果
     */
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    @ExceptionHandler(Exception.class)
    public Result handleException(Exception exception) {
        log.error("GlobalExceptionAdvice.handleException 系统异常, uri={}, type={}, message={}",
                currentUri(),
                exception.getClass().getName(),
                exception.getMessage(),
                exception);
        return Result.create(HttpStatus.INTERNAL_SERVER_ERROR.value(), ExceptionConstant.SYSTEM_INTERNAL_ERROR);
    }

    // ==================== 内部工具方法 ====================

    /**
     * 提取参数绑定校验的首条有效提示。
     *
     * @param exception 参数绑定异常
     * @return 校验提示，无有效提示时返回通用文案
     */
    private String resolveBindingMessage(BindException exception) {
        return exception.getBindingResult().getAllErrors().stream()
                .map(ObjectError::getDefaultMessage)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(ExceptionConstant.REQUEST_PARAM_VALIDATION_FAILED);
    }

    /**
     * 记录数据访问异常日志。
     * <p>统一输出请求路径、异常类型与最具体原因，便于快速定位约束冲突、连接异常等问题。</p>
     *
     * @param handler 处理方法名称
     * @param exception 数据访问异常
     */
    private void logDatabaseException(String handler, Throwable exception) {
        Throwable rootCause = NestedExceptionUtils.getMostSpecificCause(exception);
        log.error("GlobalExceptionAdvice.{} 数据库异常, uri={}, type={}, rootCause={}",
                handler,
                currentUri(),
                exception.getClass().getName(),
                rootCause.getMessage(),
                exception);
    }

    /**
     * 获取当前请求路径。
     * <p>异常处理阶段请求上下文可能已被清理，因此对空上下文做降级处理。</p>
     *
     * @return 当前请求路径，无法获取时返回 {@code unknown}
     */
    private String currentUri() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getRequestURI();
        }
        return "unknown";
    }
}
