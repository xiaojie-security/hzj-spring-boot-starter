package com.hzj.ecommerce.config;

import com.hzj.ecommerce.export.ExportFormat;
import com.hzj.ecommerce.export.ExportManager;
import com.hzj.ecommerce.export.impl.CsvExport;
import com.hzj.ecommerce.export.impl.ExcelExport;
import com.hzj.ecommerce.export.impl.JsonExport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 导出策略在 Spring 上下文中的真实装配。
 *
 * <p>本模块通过 {@code AutoConfiguration.imports} 注册配置类，没有 {@code @ComponentScan}，
 * 所以策略必须由 {@code @Bean} 显式声明。这个测试守住两件事：</p>
 * <ol>
 *     <li>三个内置策略真的被注册（一旦哪个 {@code @Bean} 被删或改成 {@code @Component}，这里直接失败）；</li>
 *     <li>{@link ExportManager} 能在启动期收集到全部策略，而不是运行期注入为空。</li>
 * </ol>
 */
class EcommerceExportConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(EcommerceExportConfiguration.class);

    @Test
    void shouldRegisterManagerAndAllFormats() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(ExportManager.class);

            ExportManager manager = context.getBean(ExportManager.class);
            assertThat(manager.formats())
                    .containsExactly(ExportFormat.CSV, ExportFormat.EXCEL, ExportFormat.JSON);
            assertThat(manager.supports(ExportFormat.EXCEL)).isTrue();
        });
    }

    @Test
    void shouldRegisterEachStrategyAsConcreteBean() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(CsvExport.class);
            assertThat(context).hasSingleBean(ExcelExport.class);
            assertThat(context).hasSingleBean(JsonExport.class);
        });
    }
}
