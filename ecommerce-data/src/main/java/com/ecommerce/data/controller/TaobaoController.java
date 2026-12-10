package com.ecommerce.data.controller;

import com.ecommerce.data.domain.dto.DetailRequest;
import com.ecommerce.data.domain.dto.PagesDetailRequest;
import com.ecommerce.data.domain.dto.PagesRequest;
import com.ecommerce.data.domain.dto.SearchRequest;
import com.ecommerce.data.service.TaobaoService;
import com.ecommerce.data.domain.vo.DetailVO;
import com.ecommerce.data.domain.vo.PagesDetailVO;
import com.ecommerce.data.domain.vo.PagesVO;
import com.ecommerce.data.domain.vo.SearchVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 淘宝采集入口（单机版）。
 *
 * <p><b>这里没有业务</b>：每个方法只做「把 DTO 交给 service，把 VO 交回去」。
 * 参数校验靠 DTO 上的注解，导出与统计在 {@code TaobaoService}，
 * 响应外壳由 {@code ResultResponseBodyAdvice} 统一包成 {@code {code, msg, data}}。
 * 想让 Controller 保持这个长度，任何"顺手算一下"的念头都该放进 service。</p>
 *
 * <p><b>全部 POST + JSON body</b>：采集接口的入参里有地址、路径、中文关键词，
 * 塞进 query string 要逐层编码；统一 POST 后前端只需一套拼装逻辑。
 * 连「搜索」这种查询语义也用 POST，是为了不为它单独维护第二种调用方式。</p>
 *
 * <p><b>端点不在请求里</b>：接管哪台浏览器由 {@code playwright.static.config.cdp.endpoint} 决定，
 * 启动期读一次。单机部署一个进程只对接一台浏览器，请求再传地址就是第二个来源。</p>
 *
 * <p>出现滑块时会原地等人工处理（{@code humanWaitSeconds}），超时返回 428 +
 * {@code needHuman}；登录态失效返回 401 + {@code needLogin}。等待期间请求线程被占用，
 * 任务量大时要换成独立线程池。</p>
 */
@RestController
@RequestMapping("/taobao")
@RequiredArgsConstructor
public class TaobaoController {

    private final TaobaoService taobaoService;

    /**
     * 采集一页搜索结果。
     *
     * @param request 搜索请求
     * @return 列表项与导出结果
     */
    @PostMapping("/search")
    public SearchVO search(@Valid @RequestBody SearchRequest request) {
        return taobaoService.search(request);
    }

    /**
     * 分页采集列表。
     *
     * <p>失败不抛异常：已采到的数据照常返回，{@code nextStartPage} 是下次续采起点。</p>
     *
     * @param request 分页请求
     * @return 采集结果、断点信息与导出结果
     */
    @PostMapping("/pages")
    public PagesVO pages(@Valid @RequestBody PagesRequest request) {
        return taobaoService.pages(request);
    }

    /**
     * 分页采集列表并给每项补一份详情。
     *
     * <p>命中人机校验的条目带 {@code detailError=challenge:...}，列表数据照常返回，
     * 人工解开后用 {@code /taobao/detail} 按 itemId 补采。</p>
     *
     * @param request 组合采集请求
     * @return 采集结果、详情统计、断点信息与导出结果
     */
    @PostMapping("/pages-detail")
    public PagesDetailVO pagesWithDetail(@Valid @RequestBody PagesDetailRequest request) {
        return taobaoService.pagesWithDetail(request);
    }

    /**
     * 单个商品详情采集。
     *
     * <p>{@code url} 与 {@code itemId} 二选一，同时给出时以 {@code itemId} 为准。
     * 两者都缺、或 url 里没有商品 id，会在进浏览器之前以 400 失败。</p>
     *
     * @param request 详情请求
     * @return 商品详情与导出结果
     */
    @PostMapping("/detail")
    public DetailVO detail(@Valid @RequestBody DetailRequest request) {
        return taobaoService.detail(request);
    }
}
