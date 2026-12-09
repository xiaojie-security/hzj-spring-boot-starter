package com.hzj.ecommerce.export.impl;

import com.hzj.ecommerce.export.Export;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportTable;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV 导出策略：RFC 4180 风格逗号分隔，UTF-8 <b>带 BOM</b>，CRLF 换行。
 *
 * <h2>几个刻意的选择</h2>
 * <ul>
 *     <li><b>带 BOM</b>：Windows 下 Excel 双击打开无 BOM 的 UTF-8 会把中文显示成乱码，
 *         这是导出功能最常见的投诉，一行 BOM 就能免掉。</li>
 *     <li><b>CRLF</b>：Excel 与多数 Windows 工具对 CRLF 兼容最好；Linux 侧也能正常读。</li>
 *     <li><b>不做公式注入转义</b>：导出内容是自家采集的数据，如果给以 {@code =} 开头的标题
 *         强行加前缀，反而会污染原始值。真要给外部不可信数据做导出，请在外面套一层清洗。</li>
 * </ul>
 *
 * <p>无状态，可安全复用为单例 Bean。</p>
 */
public class CsvExport implements Export {

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private static final String LINE_END = "\r\n";

    private static final char DELIMITER = ',';

    @Override
    public ExportFormat format() {
        return ExportFormat.CSV;
    }

    @Override
    public byte[] encode(ExportTable table) {
        StringBuilder text = new StringBuilder();
        appendRow(text, table.columns());
        for (List<Object> row : table.rows()) {
            appendRow(text, row);
        }
        byte[] body = text.toString().getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[UTF8_BOM.length + body.length];
        System.arraycopy(UTF8_BOM, 0, result, 0, UTF8_BOM.length);
        System.arraycopy(body, 0, result, UTF8_BOM.length, body.length);
        return result;
    }

    private void appendRow(StringBuilder text, List<?> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                text.append(DELIMITER);
            }
            text.append(escape(cells.get(i)));
        }
        text.append(LINE_END);
    }

    /**
     * 单元格转义：含分隔符、引号、换行或首尾空格时用双引号包裹，内部引号翻倍。
     */
    private String escape(Object value) {
        String text = text(value);
        if (text.isEmpty()) {
            return "";
        }
        boolean quote = text.indexOf(DELIMITER) >= 0
                || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0
                || text.indexOf('\r') >= 0
                || !text.equals(text.trim());
        if (!quote) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

    /**
     * 值转文本：金额走 {@code toPlainString()}，避免 1E+3 这种科学计数法进入 CSV。
     */
    private String text(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        return String.valueOf(value);
    }
}
