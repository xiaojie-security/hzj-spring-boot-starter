package com.hzj.ecommerce.export;

import com.hzj.ecommerce.export.impl.CsvExport;
import com.hzj.ecommerce.export.impl.ExcelExport;
import com.hzj.ecommerce.export.impl.JsonExport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 导出管理器的路由、扩展、失败快抛与落盘。
 */
class ExportManagerTest {

    private static final List<String> COLUMNS = List.of("站点", "标题");

    private final ExportManager manager = new ExportManager(
            List.<Export>of(new CsvExport(), new JsonExport(), new ExcelExport()));

    private ExportTable table() {
        return ExportTable.of("商品列表", COLUMNS, List.of(
                Arrays.<Object>asList("taobao", "华为 Mate 90 Pro"),
                Arrays.<Object>asList("jd", "小米 15")));
    }

    @Test
    void shouldRegisterAllBuiltInFormats() {
        assertThat(manager.formats())
                .containsExactly(ExportFormat.CSV, ExportFormat.EXCEL, ExportFormat.JSON);
        assertThat(manager.supports(ExportFormat.CSV)).isTrue();
        assertThat(manager.supports(null)).isFalse();
        assertThat(manager.contentTypes()).hasSize(3);
    }

    @Test
    void shouldRouteToMatchingStrategy() {
        byte[] csv = manager.encode(table(), ExportFormat.CSV);
        byte[] json = manager.encode(table(), ExportFormat.JSON);

        assertThat(new String(csv, StandardCharsets.UTF_8)).contains("站点,标题");
        assertThat(new String(json, StandardCharsets.UTF_8)).contains("\"columns\"");
    }

    @Test
    void shouldRejectUnregisteredFormat() {
        assertThatThrownBy(() -> manager.encode(table(), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("导出格式不能为空");
        assertThatThrownBy(() -> manager.encode(null, ExportFormat.CSV))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("导出内容不能为空");
    }

    @Test
    void shouldRejectEmptyRegistryWhenRequestingFormat() {
        ExportManager empty = new ExportManager(List.of());

        assertThat(empty.formats()).isEmpty();
        assertThatThrownBy(() -> empty.encode(table(), ExportFormat.CSV))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("未注册");
    }

    @Test
    void shouldFailFastOnDuplicateFormat() {
        assertThatThrownBy(() -> new ExportManager(List.<Export>of(new CsvExport(), new CsvExport())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("重复注册");
    }

    @Test
    void shouldFailFastOnNullStrategy() {
        assertThatThrownBy(() -> new ExportManager(Arrays.asList(new CsvExport(), null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少 format()");
    }

    @Test
    void shouldAcceptTolerateNullRegistry() {
        assertThat(new ExportManager(null).formats()).isEmpty();
    }

    @Test
    void shouldWriteFileWithGeneratedName(@TempDir Path dir) throws IOException {
        Path file = manager.write(table(), ExportFormat.CSV, dir, "商品列表");

        assertThat(file).isEqualTo(dir.resolve("商品列表.csv"));
        assertThat(file).exists();
        assertThat(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
                .contains("taobao")
                .contains("小米 15");
    }

    @Test
    void shouldCreateMissingDirectories(@TempDir Path dir) {
        Path target = dir.resolve("2026-12-09").resolve("nested").resolve("out.json");

        Path written = manager.write(table(), ExportFormat.JSON, target);

        assertThat(written).exists();
        assertThat(written.getParent()).exists();
    }

    @Test
    void shouldTreatExistingDirectoryAsDirectory(@TempDir Path dir) {
        // 传目录进来时不能对目录本身执行 Files.write，否则会抛 AccessDeniedException
        Path written = manager.write(table(), ExportFormat.EXCEL, dir);

        assertThat(written).isEqualTo(dir.resolve("商品列表.xlsx"));
        assertThat(written).exists().isRegularFile();
    }

    @Test
    void shouldTreatPathWithoutExtensionAsDirectory(@TempDir Path dir) {
        Path notExist = dir.resolve("导出目录");

        Path written = manager.write(table(), ExportFormat.CSV, notExist);

        assertThat(written).isEqualTo(notExist.resolve("商品列表.csv"));
        assertThat(written).exists();
    }

    @Test
    void shouldKeepExplicitFileName(@TempDir Path dir) {
        Path target = dir.resolve("report-2026.xlsx");

        assertThat(manager.write(table(), ExportFormat.EXCEL, target)).isEqualTo(target);
        assertThat(target).exists();
    }

    @Test
    void shouldFallBackToTableNameWhenBaseNameBlank(@TempDir Path dir) {
        Path file = manager.write(table(), ExportFormat.EXCEL, dir, "  ");

        assertThat(file.getFileName().toString()).isEqualTo("商品列表.xlsx");
    }

    @Test
    void shouldSupportCustomStrategyWithoutTouchingManager() {
        Export custom = new Export() {
            @Override
            public ExportFormat format() {
                return ExportFormat.CSV;
            }

            @Override
            public byte[] encode(ExportTable table) {
                return ("custom:" + table.rowCount()).getBytes(StandardCharsets.UTF_8);
            }
        };

        ExportManager customManager = new ExportManager(List.of(custom));

        assertThat(new String(customManager.encode(table(), ExportFormat.CSV), StandardCharsets.UTF_8))
                .isEqualTo("custom:2");
    }
}
