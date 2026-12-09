package com.hzj.playwright.detector;

import com.hzj.playwright.core.detector.challenge.entity.ChallengeHit;
import com.hzj.playwright.core.detector.challenge.enums.ChallengeType;
import com.hzj.playwright.core.detector.challenge.impl.HumanVerificationDetector;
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
 * 人机校验检测器测试：URL / 选择器 / 文案三路判定、跨 frame、可见性过滤与容错。
 */
class HumanVerificationDetectorTest {

    private static String reason(ChallengeHit hit) {
        return hit == null ? null : hit.reason();
    }

    private static String detectorName(ChallengeHit hit) {
        return hit == null ? null : hit.detector();
    }

    /**
     * 边界回归：Starter 的内置检测器不带任何站点特征。
     * 选择器（{@code #nc_1_wrapper}、{@code #baxia-dialog}）与 URL 特征（{@code punish}）
     * 属于站点知识，必须由站点层注入，否则「通用实现」会偷偷变成阿里专属实现。
     */
    @Test
    void defaultsShouldCarryNoSiteSpecificFeature() {
        HumanVerificationDetector detector = HumanVerificationDetector.defaults();

        assertThat(detector.selectors()).isEmpty();
        assertThat(detector.urlPatterns()).isEmpty();
        assertThat(detector.keywords()).isNotEmpty();
    }

    @Test
    void shouldMatchUrlPattern() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://login.example.com/member/verify.htm?x=1");
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("/verify"))
                .build();

        ChallengeHit hit = detector.detect(page);

        assertThat(reason(hit)).isEqualTo("url:/verify");
        assertThat(hit.type()).isEqualTo(ChallengeType.HUMAN_VERIFICATION);
        assertThat(detectorName(hit)).isEqualTo("human-verification");
        // 日志里不能出现 query 里的 token
        assertThat(hit.frameUrl()).isEqualTo("https://login.example.com/member/verify.htm");
    }

    @Test
    void shouldMatchVisibleSelector() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://shop.example.com/list");
        Locator box = mock(Locator.class);
        when(page.locator("#nc_1_wrapper")).thenReturn(box);
        when(box.first()).thenReturn(box);
        when(box.isVisible()).thenReturn(true);
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of("#nc_1_wrapper"))
                .build();

        assertThat(reason(detector.detect(page))).isEqualTo("selector:#nc_1_wrapper");
    }

    @Test
    void shouldMatchKeywordInVisibleText() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://shop.example.com/list");
        Locator body = mock(Locator.class);
        when(page.locator("body")).thenReturn(body);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("请拖动下方滑块完成验证");

        assertThat(reason(HumanVerificationDetector.defaults().detect(page))).isEqualTo("keyword:拖动下方滑块");
    }

    @Test
    void shouldReturnNullWhenNothingMatched() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://shop.example.com/list");
        Locator body = mock(Locator.class);
        when(page.locator(anyString())).thenReturn(body);
        when(body.first()).thenReturn(body);
        when(body.isVisible()).thenReturn(false);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("商品列表 共 100 件");

        assertThat(HumanVerificationDetector.defaults().detect(page)).isNull();
    }

    @Test
    void shouldTreatDetectionFailureAsNoHit() {
        Page page = mock(Page.class);
        when(page.url()).thenThrow(new IllegalStateException("页面已关闭"));

        assertThat(HumanVerificationDetector.defaults().detect(page)).isNull();
    }

    @Test
    void shouldSkipBrokenSelectorAndStillMatchKeyword() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://shop.example.com/list");
        when(page.locator("##bad")).thenThrow(new IllegalArgumentException("非法选择器"));
        Locator body = mock(Locator.class);
        when(page.locator("body")).thenReturn(body);
        when(body.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("安全验证");
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of("安全验证"))
                .selectors(List.of("##bad"))
                .build();

        assertThat(reason(detector.detect(page))).isEqualTo("keyword:安全验证");
    }

    @Test
    void shouldReturnNullForNullPage() {
        assertThat(HumanVerificationDetector.defaults().detect(null)).isNull();
    }

    @Test
    void shouldMatchVisibleChallengeIframeSource() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        when(page.frames()).thenReturn(List.of());
        when(page.evaluate(anyString()))
                .thenReturn(List.of("https://s.taobao.com/_____tmd_____/punish?x5secdata=1"));
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("_____tmd_____"))
                .build();

        assertThat(reason(detector.detect(page))).isEqualTo("iframe-src:_____tmd_____");
    }

    @Test
    void shouldMatchChallengeInSubFrameUrl() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame punish = mock(Frame.class);
        when(punish.url()).thenReturn("https://s.taobao.com/_____tmd_____/punish?x5secdata=1");
        when(page.frames()).thenReturn(List.of(main, punish));
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("punish"))
                .build();

        assertThat(reason(detector.detect(page))).isEqualTo("frame-url:punish");
    }

    @Test
    void shouldIgnoreHiddenPunishFrameUrl() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame hiddenPunish = mock(Frame.class);
        when(hiddenPunish.url()).thenReturn("https://s.taobao.com/_____tmd_____/punish?x5secdata=1");
        // 验证通过后 punish iframe 被隐藏但仍在 DOM 里，frameElement().isVisible()=false
        ElementHandle hiddenIframe = mock(ElementHandle.class);
        when(hiddenIframe.isVisible()).thenReturn(false);
        when(hiddenPunish.frameElement()).thenReturn(hiddenIframe);
        when(page.frames()).thenReturn(List.of(main, hiddenPunish));
        // 主文档已恢复正常：无可见 iframe、无校验选择器、无校验文案
        when(page.evaluate(anyString())).thenReturn(List.of());
        Locator body = mock(Locator.class);
        when(page.locator("body")).thenReturn(body);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表 共 100 件");
        Locator hiddenBody = mock(Locator.class);
        when(hiddenPunish.locator("body")).thenReturn(hiddenBody);
        when(hiddenBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("");
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("_____tmd_____"))
                .build();

        assertThat(detector.detect(page)).isNull();
    }

    /**
     * 回归用例：滑块已经解开、punish iframe 被隐藏，但隐藏 frame 的 body 仍能读到
     * 「请拖动下方滑块」。过滤可见性之前，这里会一直命中 keyword，人工等待只能等到超时。
     */
    @Test
    void shouldIgnoreHiddenFrameKeyword() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Locator mainBody = mock(Locator.class);
        when(main.locator("body")).thenReturn(mainBody);
        when(mainBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("华为手机 商品列表");

        Frame hiddenPunish = mock(Frame.class);
        when(hiddenPunish.url()).thenReturn("https://s.taobao.com/_____tmd_____/punish?x5secdata=1");
        ElementHandle hiddenIframe = mock(ElementHandle.class);
        when(hiddenIframe.isVisible()).thenReturn(false);
        when(hiddenPunish.frameElement()).thenReturn(hiddenIframe);
        Locator hiddenBody = mock(Locator.class);
        when(hiddenPunish.locator("body")).thenReturn(hiddenBody);
        when(hiddenBody.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("请拖动下方滑块完成验证");
        when(page.frames()).thenReturn(List.of(main, hiddenPunish));
        when(page.evaluate(anyString())).thenReturn(List.of());

        assertThat(HumanVerificationDetector.defaults().detect(page)).isNull();
    }

    @Test
    void shouldIgnoreDetachedFrame() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame detached = mock(Frame.class);
        when(detached.isDetached()).thenReturn(true);
        when(detached.url()).thenReturn("https://s.taobao.com/_____tmd_____/punish");
        when(page.frames()).thenReturn(List.of(main, detached));
        when(page.evaluate(anyString())).thenReturn(List.of());
        Locator body = mock(Locator.class);
        when(main.locator("body")).thenReturn(body);
        when(body.innerText(any(Locator.InnerTextOptions.class))).thenReturn("商品列表");
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of())
                .urlPatterns(List.of("_____tmd_____"))
                .build();

        assertThat(detector.detect(page)).isNull();
    }

    @Test
    void shouldMatchSelectorInsideSubFrame() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame punish = mock(Frame.class);
        when(punish.url()).thenReturn("https://s.taobao.com/verify");
        Locator slide = mock(Locator.class);
        when(slide.first()).thenReturn(slide);
        when(slide.isVisible()).thenReturn(true);
        when(punish.locator("#nc_1_wrapper")).thenReturn(slide);
        when(page.frames()).thenReturn(List.of(main, punish));
        HumanVerificationDetector detector = HumanVerificationDetector.builder()
                .keywords(List.of())
                .selectors(List.of("#nc_1_wrapper"))
                .build();

        assertThat(reason(detector.detect(page))).isEqualTo("selector:#nc_1_wrapper");
    }

    @Test
    void shouldMatchKeywordInsideSubFrame() {
        Page page = mock(Page.class);
        when(page.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Frame main = mock(Frame.class);
        when(main.url()).thenReturn("https://s.taobao.com/search?q=abc");
        Locator mainBody = mock(Locator.class);
        when(main.locator("body")).thenReturn(mainBody);
        when(mainBody.innerText(any(Locator.InnerTextOptions.class))).thenReturn("骨架屏加载中");
        Frame punish = mock(Frame.class);
        when(punish.url()).thenReturn("https://s.taobao.com/verify");
        Locator punishBody = mock(Locator.class);
        when(punish.locator("body")).thenReturn(punishBody);
        when(punishBody.innerText(any(Locator.InnerTextOptions.class)))
                .thenReturn("亲，请拖动下方滑块完成验证");
        when(page.frames()).thenReturn(List.of(main, punish));

        assertThat(reason(HumanVerificationDetector.defaults().detect(page))).isEqualTo("keyword:拖动下方滑块");
    }
}
