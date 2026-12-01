package com.hzj.elasticsearch.utils;

import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.hzj.elasticsearch.core.document.entity.ElasticsearchQuery;
import jakarta.json.stream.JsonGenerator;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ElasticsearchQueryConverterTest {

    @Test
    void convertsRangeBounds() {
        Query query = ElasticsearchQueryConverter.convert(
                ElasticsearchQuery.range("salePrice", new BigDecimal("10.00"), new BigDecimal("20.00")));

        assertThat(toJson(query))
                .contains("\"range\":{\"salePrice\":{\"gte\":10.00,\"lte\":20.00}}}");
    }

    @Test
    void convertsNestedSkuPriceRange() {
        ElasticsearchQuery source = ElasticsearchQuery.nested("skus",
                ElasticsearchQuery.range("skus.salePrice", new BigDecimal("10.00"), new BigDecimal("20.00")));

        String json = toJson(ElasticsearchQueryConverter.convert(source));

        assertThat(json)
                .contains("\"path\":\"skus\"")
                .contains("\"range\":{\"skus.salePrice\":{\"gte\":10.00,\"lte\":20.00}}}");
    }

    @Test
    void convertsMultiMatchAcrossLocalizedFields() {
        Query query = ElasticsearchQueryConverter.convert(ElasticsearchQuery.multiMatch(
                List.of("productName.zh-CN", "categoryName.zh-CN"), "手机"));

        assertThat(toJson(query))
                .contains("\"fields\":[\"productName.zh-CN\",\"categoryName.zh-CN\"]")
                .contains("\"query\":\"手机\"");
    }

    @Test
    void rejectsRangeWithoutBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> ElasticsearchQuery.range("skus.salePrice", null, null));
    }

    private static String toJson(Query query) {
        StringWriter writer = new StringWriter();
        JacksonJsonpMapper mapper = new JacksonJsonpMapper();
        JsonGenerator generator = mapper.jsonProvider().createGenerator(writer);
        mapper.serialize(query, generator);
        generator.close();
        return writer.toString();
    }
}
