package com.hzj.ecommerce.core.taobao.adapter;

import com.hzj.ecommerce.core.taobao.detail.TaobaoDetailParser;
import com.hzj.ecommerce.core.taobao.entity.TaobaoDetail;
import com.hzj.ecommerce.core.taobao.selector.TaobaoSelectors;
import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.service.PlaywrightService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 评价采集的校验态回归测试。
 *
 * <p>复现的现象：点了「查看全部评价」，脚本却只返回 2 条预览，Java 侧当成采集成功。
 * 真实原因是交互触发了人机校验，评价浮层没挂载；修复点是在写结果之前复查检测器，
 * 命中则等人工解除后重采一次。</p>
 */
class TaobaoSiteAdapterReviewTest {

    private static final ChallengeHit HIT = ChallengeHit.of(
            ChallengeType.HUMAN_VERIFICATION, "human-verification", "keyword:拖动下方滑块", null);

    private PlaywrightPage page;
    private TaobaoSiteAdapter adapter;
    private AtomicInteger scriptCalls;
    private String secondPayload;

    @BeforeEach
    void setUp() {
        page = mock(PlaywrightPage.class);
        TaobaoSelectors selectors = TaobaoSelectors.defaults();
        selectors.setReviewWaitMillis(0);
        // 检测器由 spy 直接覆盖，传空列表避免测试依赖真实浏览器环境
        adapter = spy(new TaobaoSiteAdapter(mock(PlaywrightService.class), selectors, List.of()));
        scriptCalls = new AtomicInteger();
        // 默认第二次正常展开；防递归用例会把它改回 2 条
        secondPayload = reviewsJson("already-open", 6);

        // 只有评价正文脚本含 "const LIMIT"；其它脚本返回 null 走已有的降级分支
        when(page.js(anyString())).thenAnswer(invocation -> {
            String script = invocation.getArgument(0);
            if (script.contains("const LIMIT")) {
                int call = scriptCalls.incrementAndGet();
                return call == 1 ? reviewsJson("show-button", 2) : secondPayload;
            }
            return null;
        });

        // 真实实现会发通知并进入 ChallengeGuard.await，这里只验证「等待分支被调用」
        doNothing().when(adapter).handleHumanChallenge(
                eq(page), any(ChallengeHit.class), nullable(PlaywrightTaskOptions.class));
    }

    @Test
    @DisplayName("展开成功却只有 2 条：复查命中校验 → 等待人工 → 重采，写入重采结果")
    void suspiciousCountRecognizesChallengeAndRetriesOnce() {
        doReturn(HIT, null).when(adapter).detectChallenge(page);

        TaobaoDetail detail = new TaobaoDetail();
        adapter.collectReviews(page, detail, -1, null);

        assertEquals(6, detail.getReviews().size());
        assertEquals("评价5", detail.getReviews().get(5).getContent());
        assertEquals(2, scriptCalls.get(), "评价脚本应执行一次重采：首次 2 条、重采 6 条");
        verify(adapter, times(1)).detectChallenge(page);
        verify(adapter, times(1)).handleHumanChallenge(eq(page), eq(HIT), isNull());
    }

    @Test
    @DisplayName("条数可疑但复查未命中：不重采，原样保留 2 条预览")
    void suspiciousCountWithoutChallengeKeepsOriginalReviews() {
        doReturn(null).when(adapter).detectChallenge(page);

        TaobaoDetail detail = new TaobaoDetail();
        adapter.collectReviews(page, detail, -1, null);

        assertEquals(2, detail.getReviews().size());
        assertEquals(1, scriptCalls.get());
        verify(adapter, times(1)).detectChallenge(page);
        verify(adapter, never()).handleHumanChallenge(any(), any(), any());
    }

    @Test
    @DisplayName("重采后仍命中校验：不再递归，最多重采一次")
    void retryHappensOnlyOnce() {
        // 人工解除后校验仍在：第二次仍是 2 条，不能再递归第三次
        secondPayload = reviewsJson("already-open", 2);
        doReturn(HIT, HIT, HIT).when(adapter).detectChallenge(page);

        TaobaoDetail detail = new TaobaoDetail();
        adapter.collectReviews(page, detail, -1, null);

        assertEquals(2, detail.getReviews().size());
        assertEquals(2, scriptCalls.get(), "重采最多一次");
        verify(adapter, times(1)).detectChallenge(page);
        verify(adapter, times(1)).handleHumanChallenge(eq(page), eq(HIT), isNull());
    }

    @Test
    @DisplayName("可疑判定：no-button 与正常条数都不触发复查")
    void suspiciousReviewCountRules() {
        assertTrue(TaobaoSiteAdapter.suspiciousReviewCount(
                new TaobaoDetailParser.ReviewPayload("show-button", 2, List.of())));
        assertTrue(TaobaoSiteAdapter.suspiciousReviewCount(
                new TaobaoDetailParser.ReviewPayload("already-open", 1, List.of())));
        assertFalse(TaobaoSiteAdapter.suspiciousReviewCount(
                new TaobaoDetailParser.ReviewPayload("no-button", 2, List.of())));
        assertFalse(TaobaoSiteAdapter.suspiciousReviewCount(
                new TaobaoDetailParser.ReviewPayload("show-button", 6, List.of())));
        assertFalse(TaobaoSiteAdapter.suspiciousReviewCount(null));
    }

    private static String reviewsJson(String opened, int count) {
        StringBuilder sb = new StringBuilder("{\"opened\":\"")
                .append(opened).append("\",\"total\":").append(count).append(",\"reviews\":[");
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"nick\":\"user").append(i)
                    .append("\",\"date\":\"2026-12-01\",\"content\":\"评价").append(i).append("\"}");
        }
        return sb.append("]}").toString();
    }
}
