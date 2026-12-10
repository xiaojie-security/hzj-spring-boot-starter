package com.ecommerce.data.support;

import com.ecommerce.data.domain.dto.ExportConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 导出配置的前置校验。
 *
 * <p>这一条的价值在于「什么时候失败」：格式写错必须在采集开始前就 400。
 * 若等到采完几十页、拿到二维表再解析格式，用户白等几分钟才被告知 {@code xlsx2}
 * 不合法 —— 这不只是体验问题，也意味着那次采集的流量和风控风险全白担。</p>
 */
class ExportSupportTest {

    /**
     * 只测不落盘的部分，导出管理器可以传 null。
     */
    private final ExportSupport support = new ExportSupport(null);

    @Test
    @DisplayName("未开启导出时不校验格式：写了怪值也不该拦请求")
    void skipsValidationWhenDisabled() {
        ExportConfig config = new ExportConfig();
        config.setEnabled(false);
        config.setFormat("xlsx2");
        assertDoesNotThrow(() -> support.validate(config));
    }

    @Test
    @DisplayName("空配置视为不导出")
    void toleratesNullConfig() {
        assertDoesNotThrow(() -> support.validate(null));
    }

    @Test
    @DisplayName("开启导出但格式不支持 → 立刻失败，并列出可选值")
    void rejectsUnsupportedFormat() {
        ExportConfig config = new ExportConfig();
        config.setEnabled(true);
        config.setFormat("xlsx2");
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> support.validate(config));
        assertTrue(error.getMessage().contains("不支持的导出格式"));
    }

    @Test
    @DisplayName("扩展名与枚举名都认：xlsx / csv / json / EXCEL")
    void acceptsExtensionAndEnumNames() {
        for (String name : new String[]{"xlsx", "csv", "json", "EXCEL", "xls", "txt"}) {
            ExportConfig config = new ExportConfig();
            config.setEnabled(true);
            config.setFormat(name);
            assertDoesNotThrow(() -> support.validate(config), "格式应被接受: " + name);
        }
    }
}
