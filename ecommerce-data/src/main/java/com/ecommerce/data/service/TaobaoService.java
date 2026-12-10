package com.ecommerce.data.service;

import com.ecommerce.data.domain.dto.DetailRequest;
import com.ecommerce.data.domain.dto.PagesDetailRequest;
import com.ecommerce.data.domain.dto.PagesRequest;
import com.ecommerce.data.domain.dto.SearchRequest;
import com.ecommerce.data.domain.vo.DetailVO;
import com.ecommerce.data.domain.vo.PagesDetailVO;
import com.ecommerce.data.domain.vo.PagesVO;
import com.ecommerce.data.domain.vo.SearchVO;

/**
 * 淘宝采集业务接口。
 *
 * <p><b>只接收 DTO、只返回 VO</b>：请求体的反序列化与响应体的序列化都在别处，
 * 本层拿到的就是已经校验过的参数对象，返回的也是可以直接吐给前端的视图对象。
 * 这样 Controller 里没有任何数据加工，换一个入口（定时任务、命令行）也不用重写拼装逻辑。</p>
 *
 * <p><b>导出在业务层完成</b>：导出配置是请求体的一部分，落盘属于业务动作，
 * 结果直接写进 VO 的 {@code export} 字段。放到 Controller 会让「采集 + 导出」
 * 这条链在两个类里各占一半。</p>
 *
 * <p><b>接管哪台浏览器不在这里决定</b>：端点来自启动期配置
 * （{@code playwright.static.config.cdp.endpoint}）。单机部署一个进程只对接一台浏览器，
 * 让请求再传一遍端点就是第二个来源。</p>
 *
 * <p>两个业务异常会穿透本层交给全局异常处理：</p>
 * <ul>
 *     <li>{@code HumanChallengeException}：等不到人工完成滑块 → 428 + {@code needHuman}；</li>
 *     <li>{@code TaobaoLoginRequiredException}：被接管浏览器里的登录态已失效 → 401 + {@code needLogin}。</li>
 * </ul>
 */
public interface TaobaoService {

    /**
     * 采集一页搜索结果。
     *
     * @param request 搜索请求
     * @return 列表项与导出结果
     */
    SearchVO search(SearchRequest request);

    /**
     * 分页采集列表，失败返回断点而不是抛异常。
     *
     * @param request 分页请求
     * @return 采集结果、断点信息与导出结果
     */
    PagesVO pages(PagesRequest request);

    /**
     * 分页采集列表并为每项补一份详情。
     *
     * @param request 组合采集请求
     * @return 采集结果、详情统计、断点信息与导出结果
     */
    PagesDetailVO pagesWithDetail(PagesDetailRequest request);

    /**
     * 采集单个商品详情。
     *
     * @param request 详情请求，{@code url} 与 {@code itemId} 二选一
     * @return 商品详情与导出结果
     */
    DetailVO detail(DetailRequest request);
}
