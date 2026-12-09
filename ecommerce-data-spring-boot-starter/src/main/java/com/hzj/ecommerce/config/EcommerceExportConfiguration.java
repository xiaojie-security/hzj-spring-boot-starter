package com.hzj.ecommerce.config;

import com.hzj.ecommerce.export.Export;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.impl.CsvExport;
import com.hzj.ecommerce.export.impl.ExcelExport;
import com.hzj.ecommerce.export.impl.JsonExport;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class EcommerceExportConfiguration {

    /**
     * 导出统一入口。容器里所有 {@link Export} Bean 都会进来，外部新增格式无需改本类。
     *
     * @param exports 全部导出策略
     * @return 导出管理器
     */
    @Bean
    public ExportManager exportManager(List<Export> exports) {
        return new ExportManager(exports);
    }

    /**
     * CSV 策略。返回具体类型而非 {@link Export}，便于测试直接注入断言。
     *
     * @return CSV 导出策略
     */
    @Bean
    public CsvExport csvExport() {
        return new CsvExport();
    }

    /**
     * Excel（.xlsx）策略。
     *
     * @return Excel 导出策略
     */
    @Bean
    public ExcelExport excelExport() {
        return new ExcelExport();
    }

    /**
     * JSON 策略。
     *
     * @return JSON 导出策略
     */
    @Bean
    public JsonExport jsonExport() {
        return new JsonExport();
    }
}
