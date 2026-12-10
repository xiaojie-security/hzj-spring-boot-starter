package com.ecommerce.data.advice;



import com.ecommerce.data.annotation.IgnoreResult;
import com.ecommerce.data.domain.result.Result;
import com.ecommerce.data.utils.AnnotationUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.lang.NonNull;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 统一响应拦截器
 * 将Controller返回的数据包装成标准RESTful格式
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class ResultResponseBodyAdvice implements ResponseBodyAdvice<Object>, Ordered {

    @Override
    public int getOrder() {
        return 1;
    }

    /**
     * 是否需要处理
     * 返回true表示需要包装，false表示不需要
     */
    @Override
    public boolean supports(@NonNull MethodParameter returnType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        return !AnnotationUtils.hasIgnoreAnnotation(returnType, IgnoreResult.class);
    }

    /**
     * 包装响应数据
     */
    @Override
    public Object beforeBodyWrite(Object body,
                                  @NonNull MethodParameter returnType,
                                  @NonNull MediaType selectedContentType,
                                  @NonNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  @NonNull ServerHttpRequest request,
                                  @NonNull ServerHttpResponse response) {

        if (body instanceof Result) {
            return body;
        }
        return Result.success(body);
    }
}

