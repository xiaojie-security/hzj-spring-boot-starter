package com.hzj.ecommerce.export;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 格式枚举的名称解析与元信息。
 */
class ExportFormatTest {

    @Test
    void ofShouldMatchEnumNameIgnoringCase() {
        assertThat(ExportFormat.of("CSV")).isEqualTo(ExportFormat.CSV);
        assertThat(ExportFormat.of(" json ")).isEqualTo(ExportFormat.JSON);
        assertThat(ExportFormat.of("excel")).isEqualTo(ExportFormat.EXCEL);
    }

    @Test
    void ofShouldMatchExtension() {
        assertThat(ExportFormat.of("xlsx")).isEqualTo(ExportFormat.EXCEL);
        assertThat(ExportFormat.of("csv")).isEqualTo(ExportFormat.CSV);
    }

    @Test
    void ofShouldMapAliases() {
        // 用户习惯说 xls，但我们统一产出 .xlsx；txt 落到 CSV
        assertThat(ExportFormat.of("xls")).isEqualTo(ExportFormat.EXCEL);
        assertThat(ExportFormat.of("txt")).isEqualTo(ExportFormat.CSV);
    }

    @Test
    void ofShouldRejectBlankAndUnknownWithHint() {
        assertThatThrownBy(() -> ExportFormat.of(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("导出格式不能为空");
        assertThatThrownBy(() -> ExportFormat.of("pdf"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不支持的导出格式")
                .hasMessageContaining("csv");
    }

    @Test
    void shouldExposeExtensionAndContentType() {
        assertThat(ExportFormat.CSV.extension()).isEqualTo("csv");
        assertThat(ExportFormat.EXCEL.extension()).isEqualTo("xlsx");
        assertThat(ExportFormat.JSON.extension()).isEqualTo("json");
        assertThat(ExportFormat.EXCEL.contentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(ExportFormat.CSV.contentType()).contains("charset=UTF-8");
    }

    @Test
    void namesShouldCoverAllValues() {
        assertThat(ExportFormat.names())
                .contains("csv")
                .contains("excel/xlsx")
                .contains("json");
    }
}
