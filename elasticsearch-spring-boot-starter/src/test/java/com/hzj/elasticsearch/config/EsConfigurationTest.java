package com.hzj.elasticsearch.config;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.hzj.elasticsearch.core.client.AbstractElasticsearchClientManager;
import com.hzj.elasticsearch.core.complete.ElasticsearchService;
import com.hzj.elasticsearch.core.document.ElasticsearchDocumentService;
import com.hzj.elasticsearch.core.index.ElasticsearchIndexService;
import com.hzj.elasticsearch.properties.ElasticsearchMode;
import com.hzj.elasticsearch.properties.ElasticsearchProperties;
import com.hzj.elasticsearch.properties.ElasticsearchScheme;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Elasticsearch 自动装配测试。
 * <p>
 * 客户端改由 {@link ElasticsearchProperties} 直接装配，不再依赖动态配置提供者。
 */
class EsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EsConfiguration.class));

    /**
     * 无任何外部配置时，应使用默认属性装配客户端与各级服务。
     */
    @Test
    void shouldRegisterAllBeansWithDefaultProperties() {
        runner.run(context -> {
            assertThat(context).hasBean(AbstractElasticsearchClientManager.ES_SERVICE_BEAN_NAME);
            assertThat(context).hasBean("elasticsearchIndexClientService");
            assertThat(context).hasBean("elasticsearchDocumentClientService");
            assertThat(context).hasBean("elasticsearchCompleteService");
            assertThat(context).hasSingleBean(ElasticsearchClient.class);

            ElasticsearchProperties properties = context.getBean(ElasticsearchProperties.class);
            assertThat(properties.getMode()).isEqualTo(ElasticsearchMode.SINGLE_NODE);
            assertThat(properties.getScheme()).isEqualTo(ElasticsearchScheme.HTTP);
            assertThat(properties.getNode().getHost()).isEqualTo("localhost");
            assertThat(properties.getNode().getPort()).isEqualTo(9200);
        });
    }

    /**
     * 配置文件中的属性应正确绑定到 {@link ElasticsearchProperties}。
     */
    @Test
    void shouldBindPropertiesFromEnvironment() {
        runner.withPropertyValues(
                        "elasticsearch.node.host=192.168.1.10",
                        "elasticsearch.node.port=9300",
                        "elasticsearch.username=elastic",
                        "elasticsearch.password=secret",
                        "elasticsearch.connect-timeout=1000")
                .run(context -> {
                    ElasticsearchProperties properties = context.getBean(ElasticsearchProperties.class);
                    assertThat(properties.getNode().getHost()).isEqualTo("192.168.1.10");
                    assertThat(properties.getNode().getPort()).isEqualTo(9300);
                    assertThat(properties.getNode().getAddress()).isEqualTo("192.168.1.10:9300");
                    assertThat(properties.getUsername()).isEqualTo("elastic");
                    assertThat(properties.getPassword()).isEqualTo("secret");
                    assertThat(properties.getConnectTimeout()).isEqualTo(1000);
                    assertThat(context).hasSingleBean(ElasticsearchClient.class);
                });
    }

    /**
     * 使用方自行提供 ElasticsearchClient Bean 时，应覆盖默认装配结果。
     */
    @Test
    void shouldBackOffWhenUserProvidesClient() {
        runner.withUserConfiguration(CustomClientConfig.class).run(context -> {
            assertThat(context).hasSingleBean(ElasticsearchClient.class);
            assertThat(context.getBean(ElasticsearchClient.class))
                    .isSameAs(context.getBean(CustomClientConfig.class).client);
        });
    }

    /**
     * 使用方自行提供索引级服务时，自动装配应退让。
     */
    @Test
    void shouldBackOffWhenUserProvidesIndexService() {
        runner.withUserConfiguration(CustomIndexServiceConfig.class).run(context -> {
            // 使用方提供的索引级服务生效，自动装配退让
            assertThat(context).hasBean("indexService");
            assertThat(context).doesNotHaveBean("elasticsearchIndexClientService");
            assertThat(context.getBean("indexService"))
                    .isSameAs(context.getBean(CustomIndexServiceConfig.class).indexService);
            // 文档级服务仍由自动装配提供
            assertThat(context).hasBean("elasticsearchDocumentClientService");
        });
    }

    /**
     * 自定义客户端配置。
     */
    @Configuration(proxyBeanMethods = false)
    static class CustomClientConfig {

        private final ElasticsearchClient client =
                AbstractElasticsearchClientManager.assembly(new ElasticsearchProperties());

        @Bean(name = AbstractElasticsearchClientManager.ES_SERVICE_BEAN_NAME)
        ElasticsearchClient client() {
            return client;
        }
    }

    /**
     * 自定义索引级服务配置。
     */
    @Configuration(proxyBeanMethods = false)
    static class CustomIndexServiceConfig {

        private final ElasticsearchIndexService indexService = mock(ElasticsearchIndexService.class);

        @Bean
        ElasticsearchIndexService indexService() {
            return indexService;
        }
    }
}
