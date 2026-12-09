package com.hzj.ecommerce.export;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 二维表的行宽规范化、空值语义与不可变性。
 */
class ExportTableTest {

    private static final List<String> COLUMNS = List.of("站点", "标题", "价格");

    @Test
    void ofShouldPadShortRowAndTruncateLongRow() {
        ExportTable table = ExportTable.of("商品", COLUMNS, List.of(
                row("taobao"),
                row("taobao", "耳机", new BigDecimal("99.00"), "多余列")));

        assertThat(table.columnCount()).isEqualTo(3);
        assertThat(table.rowCount()).isEqualTo(2);
        // 短行补 null
        assertThat(table.cell(0, 0)).isEqualTo("taobao");
        assertThat(table.cell(0, 1)).isNull();
        assertThat(table.cell(0, 2)).isNull();
        // 长行截断
        assertThat(table.rows().get(1)).hasSize(3);
        assertThat(table.cell(1, 2)).isEqualTo(new BigDecimal("99.00"));
    }

    @Test
    void ofShouldNormalizeNullInputs() {
        ExportTable table = ExportTable.of(null, null, null);

        assertThat(table.name()).isEqualTo("export");
        assertThat(table.columns()).isEmpty();
        assertThat(table.rows()).isEmpty();
        assertThat(table.isEmpty()).isTrue();
        assertThat(table.rowCount()).isZero();
    }

    @Test
    void ofShouldKeepNullColumnHeaderAsEmpty() {
        ExportTable table = ExportTable.of("商品", Arrays.asList("站点", null), List.of());

        assertThat(table.columns()).containsExactly("站点", "");
    }

    @Test
    void ofShouldSkipNullRows() {
        ExportTable table = ExportTable.of("商品", COLUMNS, Arrays.asList(null, row("taobao")));

        assertThat(table.rowCount()).isEqualTo(1);
    }

    @Test
    void emptyShouldKeepColumnsOnly() {
        ExportTable table = ExportTable.empty("空页", COLUMNS);

        assertThat(table.columnCount()).isEqualTo(3);
        assertThat(table.isEmpty()).isTrue();
        assertThat(table.name()).isEqualTo("空页");
    }

    @Test
    void shouldBeImmutableAgainstSourceMutation() {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(row("taobao")));

        ExportTable table = ExportTable.of("商品", COLUMNS, rows);
        rows.get(0).set(0, "jd");
        rows.add(new ArrayList<>(row("pdd")));

        assertThat(table.rowCount()).isEqualTo(1);
        assertThat(table.cell(0, 0)).isEqualTo("taobao");
        assertThatThrownBy(() -> table.rows().add(List.of()))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> table.columns().add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void cellShouldReturnNullWhenOutOfBounds() {
        ExportTable table = ExportTable.of("商品", COLUMNS, List.of(row("taobao")));

        assertThat(table.cell(-1, 0)).isNull();
        assertThat(table.cell(9, 0)).isNull();
        assertThat(table.cell(0, -1)).isNull();
        assertThat(table.cell(0, 9)).isNull();
    }

    @Test
    void shouldCompareByValue() {
        ExportTable left = ExportTable.of("商品", COLUMNS, List.of(row("taobao")));
        ExportTable right = ExportTable.of("商品", COLUMNS, List.of(row("taobao")));

        assertThat(left).isEqualTo(right).hasSameHashCodeAs(right);
        assertThat(left.toString()).contains("rows=1");
    }

    private static List<Object> row(Object... cells) {
        return Arrays.asList(cells);
    }
}
