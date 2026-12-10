package com.ecommerce.data.support;

import com.ecommerce.data.domain.dto.ExportConfig;
import com.ecommerce.data.domain.vo.ExportVO;
import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.ExportTable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * 采集结果落盘。
 *
 * <p><b>导出与采集解耦</b>：导出只是附加动作，失败不能把一次成功的采集变成失败响应。
 * 因此这里不抛异常，成功给文件路径与行数，失败给 {@code error}，
 * 两者都不影响调用方已拿到的数据。</p>
 *
 * <p>返回 {@link ExportVO} 而不是 Map：响应体统一由 VO 承载，
 * 不再往 {@code Map<String,Object>} 里塞零散键，前端字段有类型可依。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExportSupport {

    private final ExportManager exportManager;

    /**
     * 在开始采集之前校验导出配置。
     *
     * <p><b>为什么要在采集前校验</b>：格式写错是请求错误，若等到采完几十页、
     * 拿到二维表再 {@link ExportFormat#of} 解析，用户白等几分钟才被告知
     * {@code xlsx2} 不是合法格式。这里先解析一次，失败让请求直接 400。</p>
     *
     * <p>未开启导出时不校验：{@code format} 留着不用，写错也不该拦请求。</p>
     *
     * @param config 导出配置，可为空
     * @throws IllegalArgumentException 配置了导出但格式不受支持
     */
    public void validate(ExportConfig config) {
        if (config == null || !config.isEnabled()) {
            return;
        }
        ExportFormat.of(config.getFormat());
    }

    /**
     * 按配置把二维表写到磁盘。
     *
     * <p>未开启导出时返回 {@code null} —— VO 里该字段为空，前端据此判断
     * 「这次有没有落盘」，不需要再读一个 {@code exportEnabled} 布尔值。</p>
     *
     * @param table  待导出的二维表，可为空（为空时视为无需导出）
     * @param config 导出配置，可为空（为空等价于不导出）
     * @return 导出结果，未导出时返回 {@code null}
     * @throws IllegalArgumentException 配置的格式不受支持 —— 这是调用方写错了，
     *                                  在开始采集之前就该失败
     */
    public ExportVO write(ExportTable table, ExportConfig config) {
        if (config == null || !config.isEnabled() || table == null) {
            return null;
        }
        // 格式先解析：写错格式是请求错误，不该等采完几十页才发现
        ExportFormat format = ExportFormat.of(config.getFormat());
        Path target = resolveTarget(config.getPath());
        try {
            Path file = exportManager.write(table, format, target);
            log.info("导出完成: file={}, format={}, rows={}", file, format, table.rowCount());
            return ExportVO.builder()
                    .file(file.toString())
                    .rows(table.rowCount())
                    .format(format.name())
                    .build();
        } catch (RuntimeException e) {
            // 采集已经成功，导出失败只作为提示返回，不上升为请求失败
            log.warn("导出失败: path={}, format={}, type={}, message={}",
                    target, format, e.getClass().getSimpleName(), e.getMessage());
            return ExportVO.builder()
                    .rows(0)
                    .format(format.name())
                    .error(e.getClass().getSimpleName() + ": " + e.getMessage())
                    .build();
        }
    }

    /**
     * 解析导出目标：空白时退回桌面。
     *
     * <p>目录可直接传 —— {@link ExportManager} 会判断是目录还是文件，
     * 是目录时自动拼上「表名.扩展名」。</p>
     *
     * @param path 调用方给的目录或文件路径
     * @return 可写入的路径
     */
    private Path resolveTarget(String path) {
        return (path == null || path.isBlank())
                ? Path.of(System.getProperty("user.home"), "Desktop")
                : Path.of(path.trim());
    }
}
