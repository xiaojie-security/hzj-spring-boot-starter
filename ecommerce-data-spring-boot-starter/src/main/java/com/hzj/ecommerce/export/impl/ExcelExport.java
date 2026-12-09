package com.hzj.ecommerce.export.impl;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.alibaba.excel.write.style.column.LongestMatchColumnWidthStyleStrategy;
import com.hzj.ecommerce.export.Export;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportTable;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Excel 导出策略：用 EasyExcel 写 .xlsx，动态表头，不需要为每种商品结构定义注解模型。
 *
 * <h2>为什么是「表头 + 二维数据」这套 API</h2>
 * <p>EasyExcel 常见的用法是给实体类打 {@code @ExcelProperty} 注解，但导出列在运行期才确定
 * （用户可勾选列、不同站点字段不同），注解模型会把列写死在编译期。这里改用
 * {@code head(List<List<String>>)} + {@code doWrite(List<List<Object>>)}，
 * 列完全由 {@link ExportTable} 决定。</p>
 *
 * <h2>类型与列宽</h2>
 * <ul>
 *     <li>单元格保留原始类型：{@code BigDecimal} 写成数值、{@code Long} 写成整数，
 *         导出后可以直接在 Excel 里求和、排序。</li>
 *     <li>注册 {@link LongestMatchColumnWidthStyleStrategy} 按内容自适应列宽，
 *         免掉"打开先手动拉宽"这一手。</li>
 * </ul>
 *
 * <p>整表在内存中编码后返回字节数组，适合接口直接响应与几万行以内的文件；
 * 更大规模请改为流式写出（{@code EasyExcel.write(outputStream)} 直连响应流）。</p>
 */
public class ExcelExport implements Export {

    /**
     * Excel sheet 名长度上限。
     */
    private static final int MAX_SHEET_NAME = 31;

    /**
     * sheet 名不允许出现的字符，统一替换成短横线。
     */
    private static final String ILLEGAL_SHEET_CHARS = "[\\\\/?*\\[\\]:]";

    @Override
    public ExportFormat format() {
        return ExportFormat.EXCEL;
    }

    @Override
    public byte[] encode(ExportTable table) {
        List<List<String>> head = new ArrayList<>(table.columnCount());
        for (String column : table.columns()) {
            head.add(Collections.singletonList(column));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out)
                .head(head)
                .excelType(ExcelTypeEnum.XLSX)
                .registerWriteHandler(new LongestMatchColumnWidthStyleStrategy())
                .sheet(sheetName(table.name()))
                .doWrite(new ArrayList<>(table.rows()));
        return out.toByteArray();
    }

    /**
     * 归一 sheet 名：去掉非法字符并截断到 31 字符，避免 workbook 直接写失败。
     */
    private String sheetName(String name) {
        String safe = name == null ? "" : name.replaceAll(ILLEGAL_SHEET_CHARS, "-").trim();
        if (safe.isEmpty()) {
            safe = "Sheet1";
        }
        return safe.length() > MAX_SHEET_NAME ? safe.substring(0, MAX_SHEET_NAME) : safe;
    }
}
