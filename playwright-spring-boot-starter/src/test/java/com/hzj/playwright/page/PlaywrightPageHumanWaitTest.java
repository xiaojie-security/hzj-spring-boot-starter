package com.hzj.playwright.page;

import com.hzj.playwright.core.guard.CaptchaDetector;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 人工等待人机校验的测试：只在同一个页面上轮询，命中解除即返回，超时抛异常。
 */
class PlaywrightPageHumanWaitTest {

    private PlaywrightPage newPage(Page raw) {
        return new PlaywrightPage(mock(BrowserContext.class), raw,
                new PlaywrightRuntimeConfig(), 5000, null);
    }

    private Page mockRawPage(Locator body) {
        Page raw = mock(Page.class);
        when(raw.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(raw.frames()).thenReturn(List.of());
        when(raw.locator("body")).thenReturn(body);
        return raw;
    }

    @Test
    void shouldReturnWhenHumanSolvesChallenge() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("亲，请拖动下方滑块完成验证", "华为手机 商品列表");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThat(page.waitForHuman(CaptchaDetector.defaults(), 2000, 50)).isSameAs(page);
    }

    @Test
    void shouldThrowWhenHumanDoesNotSolveInTime() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("亲，请拖动下方滑块完成验证");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThatThrownBy(() -> page.waitForHuman(CaptchaDetector.defaults(), 120, 30))
                .isInstanceOf(HumanChallengeException.class)
                .hasMessageContaining("等待人工处理超时");
    }

    @Test
    void shouldReturnImmediatelyWhenNoChallenge() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表 共 100 件");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThat(page.waitForHuman(CaptchaDetector.defaults(), 2000, 50)).isSameAs(page);
    }
}
