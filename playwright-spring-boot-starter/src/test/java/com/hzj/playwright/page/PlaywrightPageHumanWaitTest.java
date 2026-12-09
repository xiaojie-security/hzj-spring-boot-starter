package com.hzj.playwright.page;

import com.hzj.playwright.core.detector.ChallengeDetectorManager;
import com.hzj.playwright.core.detector.entity.ChallengeHit;
import com.hzj.playwright.core.detector.enums.ChallengeType;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.exception.HumanChallengeException;
import com.hzj.playwright.provider.entity.PlaywrightRuntimeConfig;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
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

        assertThat(page.waitForHuman(ChallengeDetectorManager.defaults(), 2000, 50)).isSameAs(page);
    }

    @Test
    void shouldThrowWhenHumanDoesNotSolveInTime() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("亲，请拖动下方滑块完成验证");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThatThrownBy(() -> page.waitForHuman(ChallengeDetectorManager.defaults(), 120, 30))
                .isInstanceOf(HumanChallengeException.class)
                .hasMessageContaining("等待人工处理超时");
    }

    @Test
    void shouldReturnImmediatelyWhenNoChallenge() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表 共 100 件");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThat(page.waitForHuman(ChallengeDetectorManager.defaults(), 2000, 50)).isSameAs(page);
    }

    /**
     * 回归用例：滑块已解开，punish iframe 被隐藏但仍在 DOM 里，其 body 仍带着
     * 「请拖动下方滑块」。修复前这里会一直判定「校验未解除」直到超时。
     */
    @Test
    void shouldReturnWhenOnlyHiddenChallengeFrameLeft() {
        Page raw = mock(Page.class);
        when(raw.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Locator mainBody = mock(Locator.class);
        when(main.locator("body")).thenReturn(mainBody);
        when(mainBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("华为手机 商品列表");
        Frame hiddenPunish = mock(Frame.class);
        when(hiddenPunish.url()).thenReturn("https://s.taobao.com/_____tmd_____/punish");
        ElementHandle hiddenIframe = mock(ElementHandle.class);
        when(hiddenIframe.isVisible()).thenReturn(false);
        when(hiddenPunish.frameElement()).thenReturn(hiddenIframe);
        Locator hiddenBody = mock(Locator.class);
        when(hiddenPunish.locator("body")).thenReturn(hiddenBody);
        when(hiddenBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请拖动下方滑块完成验证");
        when(raw.frames()).thenReturn(List.of(main, hiddenPunish));
        when(raw.evaluate(any(String.class))).thenReturn(List.of());

        PlaywrightPage page = newPage(raw);

        assertThat(page.waitForHuman(ChallengeDetectorManager.defaults(), 2000, 50)).isSameAs(page);
    }

    @Test
    void shouldExposeHitTypeAndReason() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请输入验证码");
        PlaywrightPage page = newPage(mockRawPage(body));

        ChallengeHit hit = page.detectChallenge(ChallengeDetectorManager.defaults());

        assertThat(hit).isNotNull();
        assertThat(hit.type()).isEqualTo(ChallengeType.CAPTCHA);
        assertThat(hit.reason()).isEqualTo("keyword:请输入验证码");
    }

    /**
     * 没有配置任何检测器（装配层关掉检测、或直接 new 页面）时，
     * 检测恒为未命中，等待立即返回，不抛异常。
     */
    @Test
    void shouldDoNothingWhenNoDetectorConfigured() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请拖动下方滑块完成验证");
        PlaywrightPage page = newPage(mockRawPage(body));

        assertThat(page.detectChallenge(null)).isNull();
        assertThat(page.waitForHuman(null, 2000, 50)).isSameAs(page);
        assertThat(page.assertNoChallenge(null)).isSameAs(page);
    }

    /**
     * 不传检测器时使用页面级默认检测器（由装配层注入的检测链）。
     */
    @Test
    void shouldUsePageLevelDefaultDetector() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请输入验证码");
        PlaywrightPage page = new PlaywrightPage(mock(BrowserContext.class), mockRawPage(body),
                new PlaywrightRuntimeConfig(), 5000, null, true,
                ChallengeDetectorManager.defaults());

        ChallengeHit hit = page.detectChallenge(null);

        assertThat(hit).isNotNull();
        assertThat(hit.type()).isEqualTo(ChallengeType.CAPTCHA);
    }
}
