package com.ecommerce.data.notifier;

import com.ecommerce.data.support.ErrorMessages;
import com.hzj.playwright.core.entity.TaskNotification;
import com.hzj.playwright.core.notifier.TaskNotifier;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 任务通知：桌面托盘弹窗。
 *
 * <p><b>为什么单机版需要它</b>：滑块只能由坐在那台电脑前的人拖。这时候「通知」的
 * 唯一有效形式是让屏幕上蹦出一条消息 —— 日志和 webhook 都要求有人主动去看另一个地方，
 * 而弹窗不需要。客户在网页上点完「开始采集」，人本来就在这台机器前。</p>
 *
 * <p><b>降级策略</b>：无图形界面（服务器、无桌面会话、{@code -Djava.awt.headless=true}）
 * 或托盘不可用时，退回日志并留一条 warn。通知失败绝不能影响采集本身 ——
 * 框架本来就会吞掉通知器的异常，这里再自己兜一层，是为了留下可诊断的痕迹。</p>
 */
@Slf4j
public class DesktopTaskNotifier implements TaskNotifier {

    /**
     * 弹窗正文上限：Windows 通知区域放不下长文本，超长会被裁掉且显示难看。
     */
    private static final int MAX_BODY_LENGTH = 200;

    /**
     * 托盘图标边长（像素）。
     */
    private static final int ICON_SIZE = 16;

    private final String title;

    /**
     * 只尝试初始化一次：失败后每次通知都重试一遍托盘，没有意义且更慢。
     */
    private final AtomicBoolean initialized = new AtomicBoolean();

    private volatile TrayIcon trayIcon;

    /**
     * @param title 弹窗标题，空白时用默认值
     */
    public DesktopTaskNotifier(String title) {
        this.title = (title == null || title.isBlank()) ? "淘宝采集" : title.trim();
    }

    @Override
    public void notify(TaskNotification notification) {
        if (notification == null) {
            return;
        }
        String body = describe(notification);
        TrayIcon icon = ensureTrayIcon();
        if (icon == null) {
            log.warn("桌面通知不可用，已降级为日志: {}", body);
            return;
        }
        try {
            icon.displayMessage(title, body, TrayIcon.MessageType.WARNING);
        } catch (RuntimeException e) {
            log.warn("桌面通知发送失败，已降级为日志: {}, 原因: {}", body, e.getMessage());
        }
    }

    /**
     * 把通知翻译成一句人能直接看懂的话。
     *
     * <p>不直接抛 {@code notification.getMessage()}：那是给开发看的技术描述，
     * 弹窗前的人需要的是「去干什么」。阶段名是稳定契约（框架与适配器都用它），
     * 按阶段映射比解析异常文本可靠。</p>
     *
     * @param notification 通知内容
     * @return 弹窗正文
     */
    private String describe(TaskNotification notification) {
        String stage = notification.getStage() == null ? "" : notification.getStage();
        String head = switch (stage) {
            case "captcha" -> "需要人工处理验证码，请在浏览器窗口中完成";
            case "captcha-timeout" -> "等待人工处理超时，本次采集中断";
            case "paginate" -> "分页采集失败";
            default -> "采集失败";
        };
        String detail = ErrorMessages.summarize(notification.getMessage());
        String body = (detail == null || detail.isBlank()) ? head : head + "：" + detail;
        return body.length() <= MAX_BODY_LENGTH ? body : body.substring(0, MAX_BODY_LENGTH) + "…";
    }

    /**
     * 惰性初始化托盘图标。
     *
     * @return 可用的托盘图标；环境不支持时返回 {@code null}
     */
    private TrayIcon ensureTrayIcon() {
        TrayIcon existing = trayIcon;
        if (existing != null) {
            return existing;
        }
        if (!initialized.compareAndSet(false, true)) {
            return trayIcon;
        }
        boolean traySupported = SystemTray.isSupported();
        if (GraphicsEnvironment.isHeadless() || !traySupported) {
            // 把两个状态都打出来：headless=true 是 JVM 启动参数问题（入口已自动改，除非被外部覆盖）；
            // headless=false 但 tray=false 则是真的没有桌面会话（服务方式运行 / SSH / 容器）。
            log.warn("当前环境不支持系统托盘（java.awt.headless={}, SystemTray.isSupported={}），桌面通知已降级为日志",
                    System.getProperty("java.awt.headless"), traySupported);
            return null;
        }
        try {
            TrayIcon created = new TrayIcon(dotIcon(), title);
            created.setImageAutoSize(true);
            SystemTray.getSystemTray().add(created);
            trayIcon = created;
            return created;
        } catch (Exception e) {
            // AWTException 等：托盘被系统拒绝时不能把采集带崩
            log.warn("注册系统托盘图标失败，桌面通知不可用: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 画一个纯色圆点当图标。
     *
     * <p>不打包 png：一个 16×16 的图标为它多一个资源文件、多一条「文件丢了」的
     * 失败路径，不划算。</p>
     *
     * @return 托盘图标
     */
    private Image dotIcon() {
        BufferedImage image = new BufferedImage(ICON_SIZE, ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(0xE6, 0x4A, 0x19));
            graphics.fillOval(1, 1, ICON_SIZE - 2, ICON_SIZE - 2);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    /**
     * 容器关闭时把图标从托盘摘掉，避免留下一个点不动的残留图标。
     */
    @PreDestroy
    public void removeTrayIcon() {
        TrayIcon icon = trayIcon;
        if (icon != null) {
            SystemTray.getSystemTray().remove(icon);
            trayIcon = null;
        }
    }
}
