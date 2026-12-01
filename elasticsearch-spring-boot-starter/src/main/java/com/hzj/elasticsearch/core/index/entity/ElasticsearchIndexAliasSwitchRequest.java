package com.hzj.elasticsearch.core.index.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 在一个原子 aliases 请求中切换索引别名。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ElasticsearchIndexAliasSwitchRequest {

    /**
     * 业务别名。
     */
    private String aliasName;

    /**
     * 接收别名的新索引。
     */
    private String addIndexName;

    /**
     * 当前持有别名、需要移除别名的索引。
     */
    private List<String> removeIndexNames;
}
