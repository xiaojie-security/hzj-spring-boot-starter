package com.hzj.playwright.detector;

import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.detector.challenge.impl.CaptchaDetector;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 验证码检测器测试：图形 / 短信验证码的文案、选择器、URL 特征与可见性过滤。
 */
class CaptchaDetectorTest {

    /**
     * 边界回归：内置选择器只保留跨站点命名，站点专有 id（如 {@code #J_CheckCode}）
     * 必须由站点层注入。
     */
    @Test
    void defaultsShouldCarryNoSiteSpecificSelector() {
        CaptchaDetector detector = CaptchaDetector.defaults();

        assertThat(detector.selectors()).doesNotContain("#J_CheckCode");
        assertThat(detector.selectors()).contains("img[src*=\"captcha\"]");
        assertThat(detector.urlPatterns()).isEmpty();
    }

    @Test
    void shouldMatchCaptchaKeyword() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://login.example.com/member/login");
        Locator body = mock(Locator.class);
        when(page.locator("body")).thenReturn(body);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请输入验证码");

        ChallengeHit hit = CaptchaDetector.defaults().detect(page);

        assertThat(hit).isNotNull();
        assertThat(hit.type()).isEqualTo(ChallengeType.CAPTCHA);
        assertThat(hit.detector()).isEqualTo("captcha");
        assertThat(hit.reason()).isEqualTo("keyword:请输入验证码");
    }

    @Test
    void shouldMatchCaptchaInputSelector() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://login.example.com/member/login");
        Locator input = mock(Locator.class);
        when(page.locator("input[name*=\"captcha\"]")).thenReturn(input);
        when(input.first()).thenReturn(input);
        when(input.isVisible()).thenReturn(true);
        CaptchaDetector detector = CaptchaDetector.builder()
                .keywords(List.of())
                .selectors(List.of("input[name*=\"captcha\"]"))
                .build();

        assertThat(detector.detect(page).reason()).isEqualTo("selector:input[name*=\"captcha\"]");
    }

    @Test
    void shouldMatchCaptchaUrl() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://example.com/captcha/image.do?t=1");
        CaptchaDetector detector = CaptchaDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("/captcha"))
                .build();

        ChallengeHit hit = detector.detect(page);

        assertThat(hit.reason()).isEqualTo("url:/captcha");
        assertThat(hit.frameUrl()).isEqualTo("https://example.com/captcha/image.do");
    }

    /**
     * 表单里常驻隐藏的验证码容器，登录成功后仍在 DOM 中；不过滤可见性会被反复误判。
     */
    @Test
    void shouldIgnoreHiddenCaptchaBox() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://example.com/list");
        Locator hidden = mock(Locator.class);
        when(page.locator(anyString())).thenReturn(hidden);
        when(hidden.first()).thenReturn(hidden);
        when(hidden.isVisible()).thenReturn(false);
        when(hidden.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表");

        assertThat(CaptchaDetector.defaults().detect(page)).isNull();
    }

    @Test
    void shouldIgnoreCaptchaTextInHiddenFrame() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://example.com/list");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://example.com/list");
        Locator mainBody = mock(Locator.class);
        when(main.locator("body")).thenReturn(mainBody);
        when(mainBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表");

        Frame hidden = mock(Frame.class);
        when(hidden.url()).thenReturn("https://example.com/captcha/frame");
        ElementHandle hiddenIframe = mock(ElementHandle.class);
        when(hiddenIframe.isVisible()).thenReturn(false);
        when(hidden.frameElement()).thenReturn(hiddenIframe);
        Locator hiddenBody = mock(Locator.class);
        when(hidden.locator("body")).thenReturn(hiddenBody);
        when(hiddenBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请输入验证码");
        when(page.frames()).thenReturn(List.of(main, hidden));
        when(page.evaluate(anyString())).thenReturn(List.of());

        assertThat(CaptchaDetector.defaults().detect(page)).isNull();
    }
}
