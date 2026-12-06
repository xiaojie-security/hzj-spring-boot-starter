package com.hzj.test.controller;

import com.hzj.ecommerce.core.taobao.adapter.TaobaoSiteAdapter;
import com.hzj.ecommerce.core.taobao.exception.TaobaoLoginRequiredException;
import com.hzj.ecommerce.domain.entity.ProductItem;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.exception.HumanChallengeException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 淘宝采集演示入口。
 *
 * <p>默认开启「人工接管」：出现滑块时先通知，再原地暂停等待人工在浏览器里拖动，
 * 解开后继续采集；只有等待超时才抛异常。等待期间请求线程被占用，
 * 生产应用应把任务放到独立线程池或异步执行。</p>
 */
@RestController
@RequestMapping("/taobao")
@RequiredArgsConstructor
@Slf4j
public class TaobaoController {

    /**
     * 默认人工等待时长：90 秒，够拖一次滑块。
     */
    private static final long DEFAULT_HUMAN_WAIT_SECONDS = 90;

    private final TaobaoSiteAdapter siteAdapter;

    private final TaskNotifier notifier;

    @GetMapping("/search")
    public Object search(@RequestParam("keyword") String keyword,
                         @RequestParam(value = "pageNo", defaultValue = "1") int pageNo,
                         @RequestParam(value = "humanWaitSeconds",
                                 defaultValue = "" + DEFAULT_HUMAN_WAIT_SECONDS) long humanWaitSeconds) {
        PlaywrightTaskOptions options = humanWaitSeconds > 0
                ? PlaywrightTaskOptions.humanWait(Duration.ofSeconds(humanWaitSeconds), notifier)
                : PlaywrightTaskOptions.defaults();
        try {
            List<ProductItem> items = siteAdapter.search(keyword, pageNo, options);
            log.info("淘宝搜索完成: keyword={}, pageNo={}, size={}", keyword, pageNo, items.size());
            return items;
        } catch (HumanChallengeException e) {
            // 人工没在窗口内完成验证：返回结构化提示，不把堆栈抛给调用方
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", false);
            body.put("needHuman", true);
            body.put("reason", e.getReason());
            body.put("message", "淘宝要求人机校验，请在浏览器窗口中完成验证后重试，"
                    + "或调大 humanWaitSeconds");
            return body;
        } catch (TaobaoLoginRequiredException e) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", false);
            body.put("needLogin", true);
            body.put("message", e.getMessage());
            return body;
        }
    }
}
