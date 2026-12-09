package com.hzj.playwright.core.service.impl;

import com.hzj.playwright.core.client.BrowserManager;
import com.hzj.playwright.core.entity.ExtractedElement;
import com.hzj.playwright.core.entity.LinkInfo;
import com.hzj.playwright.core.entity.PageSnapshot;
import com.hzj.playwright.core.entity.PaginationResult;
import com.hzj.playwright.core.entity.PlaywrightPageTaskOptions;
import com.hzj.playwright.core.entity.PlaywrightTaskOptions;
import com.hzj.playwright.core.notifier.TaskNotifier;
import com.hzj.playwright.core.page.PlaywrightPage;
import com.hzj.playwright.core.pagination.PageCollector;
import com.hzj.playwright.core.pagination.PageTurner;
import com.hzj.playwright.core.pagination.PaginationSupport;
import com.hzj.playwright.core.service.PlaywrightService;
import com.hzj.playwright.core.task.TaskRetrySupport;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

/**
 * 默认采集服务实现，所有采集方法都通过 {@link BrowserManager#execute} 使用独立页面。
 */
public class DefaultPlaywrightService implements PlaywrightService {

    private final BrowserManager browserManager;

    public DefaultPlaywrightService(BrowserManager browserManager) {
        this.browserManager = Objects.requireNonNull(browserManager, "BrowserManager 不能为空");
    }

    @Override
    public <T> T execute(Function<PlaywrightPage, T> action) {
        return browserManager.execute(action);
    }

    @Override
    public <T> T execute(TaskNotifier notifier, Function<PlaywrightPage, T> action) {
        return browserManager.execute(notifier, action);
    }

    @Override
    public <T> T execute(PlaywrightTaskOptions options, Function<PlaywrightPage, T> action) {
        return browserManager.execute(options, action);
    }

    @Override
    public void run(Consumer<PlaywrightPage> action) {
        browserManager.run(action);
    }

    @Override
    public void run(TaskNotifier notifier, Consumer<PlaywrightPage> action) {
        browserManager.run(notifier, action);
    }

    @Override
    public void run(PlaywrightTaskOptions options, Consumer<PlaywrightPage> action) {
        browserManager.run(options, action);
    }

    @Override
    public <T> PaginationResult<T> paginate(PlaywrightPageTaskOptions options,
                                            IntFunction<String> urlAt,
                                            PageCollector<T> collector) {
        return paginate(options, urlAt, PageTurner.navigate(), collector);
    }

    @Override
    public <T> PaginationResult<T> paginate(PlaywrightPageTaskOptions options,
                                            IntFunction<String> urlAt,
                                            PageTurner turner,
                                            PageCollector<T> collector) {
        Objects.requireNonNull(urlAt, "分页地址生成器不能为空");
        Objects.requireNonNull(turner, "翻页动作不能为空");
        Objects.requireNonNull(collector, "页面采集器不能为空");
        PlaywrightPageTaskOptions effective = options == null
                ? PlaywrightPageTaskOptions.of(1, 1)
                : options;
        return browserManager.execute(effective.getTaskOptions(),
                page -> PaginationSupport.run(effective, urlAt, turner, collector, page));
    }

    @Override
    public PlaywrightPage open(String url) {
        return open(url, PlaywrightTaskOptions.defaults());
    }

    @Override
    public PlaywrightPage open(String url, TaskNotifier notifier) {
        return open(url, PlaywrightTaskOptions.abort(notifier));
    }

    @Override
    public PlaywrightPage open(String url, PlaywrightTaskOptions options) {
        return TaskRetrySupport.run("open", options, context -> {
            PlaywrightPage page = browserManager.newPage(options);
            context.bindPage(page);
            try {
                PlaywrightPage opened = page.open(url);
                context.bindPage(opened);
                return opened;
            } catch (RuntimeException e) {
                try {
                    page.close();
                } catch (RuntimeException ignored) {
                    // 关闭失败不影响原异常与通知
                }
                throw e;
            }
        });
    }

    @Override
    public String text(String url) {
        return browserManager.execute(page -> page.open(url).text());
    }

    @Override
    public String text(String url, String selector) {
        return browserManager.execute(page -> page.open(url).text(selector));
    }

    @Override
    public List<ExtractedElement> extract(String url, String selector) {
        return browserManager.execute(page -> page.open(url).extract(selector));
    }

    @Override
    public List<String> extractAttribute(String url, String selector, String attribute) {
        return browserManager.execute(page -> page.open(url).extractAttribute(selector, attribute));
    }

    @Override
    public List<LinkInfo> links(String url) {
        return browserManager.execute(page -> page.open(url).links());
    }

    @Override
    public List<Map<String, String>> table(String url, String selector) {
        return browserManager.execute(page -> page.open(url).table(selector));
    }

    @Override
    public Object js(String url, String expression) {
        return browserManager.execute(page -> page.open(url).js(expression));
    }

    @Override
    public PageSnapshot snapshot(String url) {
        return browserManager.execute(page -> page.open(url).snapshot());
    }

    @Override
    public byte[] screenshot(String url, Path path, boolean fullPage) {
        return browserManager.execute(page -> page.open(url).screenshot(path, fullPage));
    }

    @Override
    public byte[] pdf(String url, Path path) {
        return browserManager.execute(page -> page.open(url).pdf(path));
    }

    @Override
    public void saveStorageState(Path path, Consumer<PlaywrightPage> loginFlow) {
        Objects.requireNonNull(loginFlow, "登录流程不能为空");
        browserManager.run(page -> {
            loginFlow.accept(page);
            page.saveStorageState(path);
        });
    }
}
