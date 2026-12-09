package com.hzj.playwright.detector;

import com.hzj.playwright.core.detector.challenge.ChallengeDetector;
import com.hzj.playwright.core.detector.challenge.ChallengeGuard;
import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.detector.challenge.impl.CaptchaDetector;
import com.hzj.playwright.core.detector.challenge.impl.HumanVerificationDetector;
import com.hzj.playwright.exception.HumanChallengeException;
import com.microsoft.playwright.ElementHandle;
import com.microsoft.playwright.Frame;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 人机校验执行入口的测试：检测与人工等待都在页面之外完成，页面对象不参与。
 */
class ChallengeGuardTest {

    /**
     * 调用方自己持有的一组检测器，顺序即执行顺序。
     */
    private static final List<ChallengeDetector> DETECTORS = List.of(
            HumanVerificationDetector.defaults(), CaptchaDetector.defaults());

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
        Page raw = mockRawPage(body);

        assertThatCode(() -> ChallengeGuard.await(raw, DETECTORS, 2000, 50))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldThrowWhenHumanDoesNotSolveInTime() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("亲，请拖动下方滑块完成验证");
        Page raw = mockRawPage(body);

        assertThatThrownBy(() -> ChallengeGuard.await(raw, DETECTORS, 120, 30))
                .isInstanceOf(HumanChallengeException.class)
                .hasMessageContaining("等待人工处理超时");
    }

    @Test
    void shouldReturnImmediatelyWhenNoChallenge() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表 共 100 件");
        Page raw = mockRawPage(body);

        assertThatCode(() -> ChallengeGuard.await(raw, DETECTORS, 2000, 50))
                .doesNotThrowAnyException();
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

        assertThatCode(() -> ChallengeGuard.await(raw, DETECTORS, 2000, 50))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldExposeHitTypeAndReason() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请输入验证码");

        ChallengeHit hit = ChallengeGuard.detect(mockRawPage(body), CaptchaDetector.defaults());

        assertThat(hit).isNotNull();
        assertThat(hit.type()).isEqualTo(ChallengeType.CAPTCHA);
        assertThat(hit.reason()).isEqualTo("keyword:请输入验证码");
    }

    /**
     * 没有配置检测器（装配层关掉检测、或调用方没传）时不做任何检测：
     * 返回未命中，等待立即返回，不抛异常。
     */
    @Test
    void shouldDoNothingWhenNoDetectorConfigured() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请拖动下方滑块完成验证");
        Page raw = mockRawPage(body);

        assertThat(ChallengeGuard.detect(raw, null)).isNull();
        assertThat(ChallengeGuard.detect(null, CaptchaDetector.defaults())).isNull();
        assertThatCode(() -> ChallengeGuard.await(raw, (ChallengeDetector) null, 2000, 50))
                .doesNotThrowAnyException();
        assertThatCode(() -> ChallengeGuard.assertNone(raw, null)).doesNotThrowAnyException();
    }

    @Test
    void shouldThrowOnAssertNoneWhenChallengePresent() {
        Locator body = mock(Locator.class);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("请完成安全验证");
        Page raw = mockRawPage(body);

        assertThatThrownBy(() -> ChallengeGuard.assertNone(raw, HumanVerificationDetector.defaults()))
                .isInstanceOf(HumanChallengeException.class)
                .hasMessageContaining("human-verification");
    }
}
