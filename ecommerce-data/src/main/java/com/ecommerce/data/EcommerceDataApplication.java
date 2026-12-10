package com.ecommerce.data;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class EcommerceDataApplication {
    public static void main(String[] args) {
        // SpringApplication 默认把 java.awt.headless 设为 true（为了兼容无图形服务器），
        // 且该动作发生在加载 application.yml 之前，spring.main.headless 来不及影响 AWT。
        // 桌面弹窗依赖 SystemTray，必须在 run() 之前把属性改回来。
        // 无桌面会话环境下 SystemTray.isSupported() 仍会返回 false，通知器会自动降级为日志。
        System.setProperty("java.awt.headless", "false");
        SpringApplication.run(EcommerceDataApplication.class, args);
    }
}
