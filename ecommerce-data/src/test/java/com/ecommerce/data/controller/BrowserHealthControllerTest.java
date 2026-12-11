package com.ecommerce.data.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 健康检查端点的端到端验证：从 HTTP 请求到统一响应外壳的完整链路。
 *
 * <p>当前测试机未启动 CDP 浏览器，因此断言失败态（healthy=false + status），
 * 重点验证「探测失败也返回 200 且给出结构化状态」——这正是该端点区别于采集接口
 * 的关键行为：不能被全局异常处理器包成 503 而丢失 status 分类。</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
class BrowserHealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("GET /health 返回结构化健康状态，失败态仍是 HTTP 200")
    void healthReturnsStructuredResult() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.healthy").value(false))
                .andExpect(jsonPath("$.data.status").exists())
                .andExpect(jsonPath("$.data.mode").exists())
                .andExpect(jsonPath("$.data.error").exists());
    }
}
