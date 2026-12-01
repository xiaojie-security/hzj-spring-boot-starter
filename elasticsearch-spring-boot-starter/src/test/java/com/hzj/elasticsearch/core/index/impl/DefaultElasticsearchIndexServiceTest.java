package com.hzj.elasticsearch.core.index.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.indices.ElasticsearchIndicesClient;
import co.elastic.clients.elasticsearch.indices.UpdateAliasesRequest;
import co.elastic.clients.elasticsearch.indices.UpdateAliasesResponse;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import com.hzj.elasticsearch.core.index.entity.ElasticsearchIndexAliasSwitchRequest;
import jakarta.json.spi.JsonProvider;
import jakarta.json.stream.JsonGenerator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.StringWriter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultElasticsearchIndexServiceTest {

    @Test
    void switchesAliasWithOneAtomicUpdateRequest() throws Exception {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        ElasticsearchIndicesClient indicesClient = mock(ElasticsearchIndicesClient.class);
        UpdateAliasesResponse response = mock(UpdateAliasesResponse.class);
        when(client.indices()).thenReturn(indicesClient);
        when(indicesClient.updateAliases(any(UpdateAliasesRequest.class))).thenReturn(response);
        when(response.acknowledged()).thenReturn(true);

        DefaultElasticsearchIndexService service = new DefaultElasticsearchIndexService(client);
        ElasticsearchIndexAliasSwitchRequest request = ElasticsearchIndexAliasSwitchRequest.builder()
                .aliasName("products")
                .addIndexName("products-v2")
                .removeIndexNames(List.of("products-v1"))
                .build();

        service.switchAlias(request);

        ArgumentCaptor<UpdateAliasesRequest> requestCaptor = ArgumentCaptor.forClass(UpdateAliasesRequest.class);
        verify(indicesClient, times(1)).updateAliases(requestCaptor.capture());
        String json = toJson(requestCaptor.getValue());
        int removeIndex = json.indexOf("\"remove\"");
        int addIndex = json.indexOf("\"add\"");
        assertThat(removeIndex).isGreaterThanOrEqualTo(0);
        assertThat(addIndex).isGreaterThan(removeIndex);
        assertThat(json).contains("products-v1", "products-v2", "products");
    }

    private static String toJson(UpdateAliasesRequest request) {
        StringWriter writer = new StringWriter();
        JsonGenerator generator = JsonProvider.provider().createGenerator(writer);
        new JacksonJsonpMapper().serialize(request, generator);
        generator.close();
        return writer.toString();
    }
}
