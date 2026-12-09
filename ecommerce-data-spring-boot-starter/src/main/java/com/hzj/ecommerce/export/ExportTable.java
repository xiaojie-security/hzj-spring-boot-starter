package com.hzj.ecommerce.export;

import com.hzj.ecommerce.export.Export;
import com.hzj.ecommerce.export.ProductExports;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 导出用的二维表：表名 + 列头 + 行数据，是"业务模型"与"文件格式"之间的唯一契约。
 *
 * <h2>为什么要有这一层</h2>
 * <p>如果让每个 {@link Export} 实现自己去读 {@code ProductItem}，那么每加一种格式就要重写一遍
 * "取哪个字段、列叫什么、空值怎么显示"；反过来每改一次列，就要改三处。
 * 抽出这张表之后：列只定义一次（{@link ProductExports}），格式只写一次。</p>
 *
 * <h2>值语义</h2>
 * <ul>
 *     <li>行内保留<b>原始类型</b>（{@code BigDecimal} / {@code Long} / {@code String}），
 *         不预先转成字符串 —— 否则 Excel 里的金额会变成文本，无法求和。</li>
 *     <li>每行长度强制等于列数：短了补 {@code null}，长了截断，构造时就规范化，
 *         免得每个格式实现各写一遍防御代码。</li>
 *     <li>不可变：构造时拷贝入参，之后改原 List 不会影响已建好的表。</li>
 * </ul>
 */
public final class ExportTable {

    private final String name;

    private final List<String> columns;

    private final List<List<Object>> rows;

    private ExportTable(String name, List<String> columns, List<List<Object>> rows) {
        this.name = name;
        this.columns = columns;
        this.rows = rows;
    }

    /**
     * 组装一张表，并规范化行宽。
     *
     * @param name    表名，用作 Excel 的 sheet 名与默认文件名；为空时回落 {@code export}
     * @param columns 列头，按显示顺序；为 {@code null} 时视为无列
     * @param rows    行数据，元素可为 {@code null}；为 {@code null} 时视为无数据
     * @return 不可变二维表
     */
    public static ExportTable of(String name, List<String> columns, List<List<Object>> rows) {
        List<String> headers = new ArrayList<>();
        if (columns != null) {
            for (String column : columns) {
                headers.add(column == null ? "" : column);
            }
        }
        List<String> finalHeaders = Collections.unmodifiableList(headers);

        int width = finalHeaders.size();
        List<List<Object>> normalized = new ArrayList<>();
        if (rows != null) {
            for (List<Object> row : rows) {
                if (row == null) {
                    continue;
                }
                List<Object> cells = new ArrayList<>(width);
                for (int i = 0; i < width; i++) {
                    cells.add(i < row.size() ? row.get(i) : null);
                }
                normalized.add(Collections.unmodifiableList(cells));
            }
        }

        String tableName = (name == null || name.isBlank()) ? "export" : name.trim();
        return new ExportTable(tableName, finalHeaders, Collections.unmodifiableList(normalized));
    }

    /**
     * 只有列头的空表，便于导出"本次没有数据"的结果文件。
     *
     * @param name    表名
     * @param columns 列头
     * @return 空表
     */
    public static ExportTable empty(String name, List<String> columns) {
        return of(name, columns, List.of());
    }

    /**
     * 表名。
     *
     * @return 表名，永不为空
     */
    public String name() {
        return name;
    }

    /**
     * 列头，不可变。
     *
     * @return 列头列表
     */
    public List<String> columns() {
        return columns;
    }

    /**
     * 行数据，不可变；每行长度等于 {@link #columnCount()}。
     *
     * @return 行列表
     */
    public List<List<Object>> rows() {
        return rows;
    }

    /**
     * 列数。
     *
     * @return 列数
     */
    public int columnCount() {
        return columns.size();
    }

    /**
     * 行数。
     *
     * @return 行数
     */
    public int rowCount() {
        return rows.size();
    }

    /**
     * 是否没有任何数据行（可能仍有列头）。
     *
     * @return true 表示只有表头
     */
    public boolean isEmpty() {
        return rows.isEmpty();
    }

    /**
     * 取单元格，越界返回 {@code null}。
     *
     * @param rowIndex 行下标，从 0 开始
     * @param colIndex 列下标，从 0 开始
     * @return 单元格原始值
     */
    public Object cell(int rowIndex, int colIndex) {
        if (rowIndex < 0 || rowIndex >= rows.size()) {
            return null;
        }
        List<Object> row = rows.get(rowIndex);
        return colIndex < 0 || colIndex >= row.size() ? null : row.get(colIndex);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ExportTable other)) {
            return false;
        }
        return name.equals(other.name)
                && columns.equals(other.columns)
                && rows.equals(other.rows);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, columns, rows);
    }

    @Override
    public String toString() {
        return "ExportTable{name='" + name + "', columns=" + columns.size()
                + ", rows=" + rows.size() + '}';
    }
}
