package com.hzj.ecommerce.export;

import com.hzj.ecommerce.export.Export;

/**
 * 导出格式：策略的唯一标识，同时携带落盘需要的扩展名与 Content-Type。
 *
 * <p>新增格式时的动作固定为两步：这里加一个枚举项，再写一个 {@link Export} 实现。
 * 枚举值本身不承载任何写文件逻辑，避免"枚举里塞 switch"的老套路。</p>
 */
public enum ExportFormat {

    /**
     * 逗号分隔文本，UTF-8 带 BOM，Excel 双击可直接打开。
     */
    CSV("csv", "text/csv;charset=UTF-8"),

    /**
     * Excel 2007+ 工作簿（.xlsx），金额与数字保留数值类型，可直接求和。
     */
    EXCEL("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),

    /**
     * JSON，二维表原样输出（name + columns + rows），便于前端或下游程序消费。
     */
    JSON("json", "application/json;charset=UTF-8");

    private final String extension;

    private final String contentType;

    ExportFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    /**
     * 文件扩展名，不含点。
     *
     * @return 如 {@code csv} / {@code xlsx} / {@code json}
     */
    public String extension() {
        return extension;
    }

    /**
     * HTTP 响应用 Content-Type，已带 charset。
     *
     * @return Content-Type
     */
    public String contentType() {
        return contentType;
    }

    /**
     * 按名称解析格式，容忍大小写、前后空格与常见别名。
     *
     * <p>别名只做兼容用途：{@code xls} 落到 {@link #EXCEL}（我们统一产出 .xlsx），
     * {@code txt} 落到 {@link #CSV}。无法识别时抛异常而不是返回 null，
     * 避免调用方拿到 null 再在别处空指针。</p>
     *
     * @param name 格式名，如 {@code CSV}、{@code xlsx}
     * @return 枚举项，永不为 null
     * @throws IllegalArgumentException 名称为空或不受支持
     */
    public static ExportFormat of(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("导出格式不能为空，可选值：" + names());
        }
        String normalized = name.trim().toLowerCase();
        for (ExportFormat format : values()) {
            if (format.extension.equals(normalized) || format.name().equalsIgnoreCase(normalized)) {
                return format;
            }
        }
        if ("xls".equals(normalized)) {
            return EXCEL;
        }
        if ("txt".equals(normalized)) {
            return CSV;
        }
        throw new IllegalArgumentException("不支持的导出格式：" + name + "，可选值：" + names());
    }

    /**
     * 所有可识别名称，用于异常提示。
     *
     * @return 如 {@code csv, excel/xlsx, json}
     */
    public static String names() {
        StringBuilder text = new StringBuilder();
        for (ExportFormat format : values()) {
            if (!text.isEmpty()) {
                text.append(", ");
            }
            text.append(format.name().toLowerCase()).append('/').append(format.extension);
        }
        return text.toString();
    }
}
