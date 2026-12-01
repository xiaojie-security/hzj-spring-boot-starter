package com.hzj.elasticsearch.utils;

import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.Refresh;
import co.elastic.clients.json.JsonData;
import co.elastic.clients.elasticsearch._types.query_dsl.Query;
import com.hzj.elasticsearch.core.document.entity.ElasticsearchQuery;
import com.hzj.elasticsearch.core.enums.ElasticsearchRefreshPolicy;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 将 Starter 自定义查询转换为 Elasticsearch 官方查询对象。
 *
 * <p>该类只在实现层使用，官方 Query 类型不会出现在 Starter 公开接口中。</p>
 */
public final class ElasticsearchQueryConverter {

    private ElasticsearchQueryConverter() {
    }

    /**
     * 转换查询条件。
     *
     * @param source 自定义查询条件
     * @return 官方查询对象
     */
    public static Query convert(ElasticsearchQuery source) {
        if (source == null || source.getType() == null) {
            return Query.of(query -> query.matchAll(matchAll -> matchAll));
        }
        return switch (source.getType()) {
            case MATCH_ALL -> Query.of(query -> query.matchAll(matchAll -> matchAll));
            case TERM -> Query.of(query -> query.term(term -> term
                    .field(requireText(source.getField(), "term 查询字段不能为空"))
                    .value(toFieldValue(source.getValue()))));
            case MATCH -> Query.of(query -> query.match(match -> match
                    .field(requireText(source.getField(), "match 查询字段不能为空"))
                    .query(toFieldValue(source.getValue()))));
            case EXISTS -> Query.of(query -> query.exists(exists -> exists
                    .field(requireText(source.getField(), "exists 查询字段不能为空"))));
            case IDS -> Query.of(query -> query.ids(ids -> ids
                    .values(Objects.requireNonNull(source.getValues(), "ids 查询值不能为空"))));
            case QUERY_STRING -> Query.of(query -> query.queryString(queryString -> queryString
                    .query(requireText(source.getQueryString(), "query_string 查询内容不能为空"))));
            case BOOL -> Query.of(query -> query.bool(bool -> bool
                    .must(convertList(source.getMust()))
                    .filter(convertList(source.getFilter()))
                    .should(convertList(source.getShould()))
                    .mustNot(convertList(source.getMustNot()))));
            case RANGE -> Query.of(query -> query.range(range -> range.untyped(untyped -> {
                untyped.field(requireText(source.getField(), "range 查询字段不能为空"));
                if (source.getGte() != null) {
                    untyped.gte(JsonData.of(source.getGte()));
                }
                if (source.getLte() != null) {
                    untyped.lte(JsonData.of(source.getLte()));
                }
                if (source.getGte() == null && source.getLte() == null) {
                    throw new IllegalArgumentException("range 查询至少需要一个边界");
                }
                return untyped;
            })));
            case NESTED -> Query.of(query -> query.nested(nested -> nested
                    .path(requireText(source.getPath(), "nested 查询路径不能为空"))
                    .query(convert(Objects.requireNonNull(source.getNestedQuery(), "nested 查询条件不能为空")))));
            case MULTI_MATCH -> Query.of(query -> query.multiMatch(multiMatch -> multiMatch
                    .fields(requireFields(source.getFields()))
                    .query(requireText(source.getQueryString(), "multi_match 查询内容不能为空"))));
        };
    }

    /**
     * 转换刷新策略。
     *
     * @param policy Starter 刷新策略
     * @return 官方刷新策略
     */
    public static Refresh convertRefresh(ElasticsearchRefreshPolicy policy) {
        if (policy == null || policy == ElasticsearchRefreshPolicy.NONE) {
            return Refresh.False;
        }
        return policy == ElasticsearchRefreshPolicy.IMMEDIATE ? Refresh.True : Refresh.WaitFor;
    }

    private static List<Query> convertList(List<ElasticsearchQuery> queries) {
        if (queries == null || queries.isEmpty()) {
            return Collections.emptyList();
        }
        return queries.stream().map(ElasticsearchQueryConverter::convert).toList();
    }

    private static FieldValue toFieldValue(Object value) {
        if (value == null) {
            return FieldValue.NULL;
        }
        if (value instanceof Boolean booleanValue) {
            return FieldValue.of(booleanValue);
        }
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return FieldValue.of(((Number) value).longValue());
        }
        if (value instanceof Number number) {
            return FieldValue.of(number.doubleValue());
        }
        return FieldValue.of(String.valueOf(value));
    }

    private static String requireText(String value, String message) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }

    private static List<String> requireFields(List<String> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new IllegalArgumentException("multi_match 查询字段不能为空");
        }
        return fields.stream().map(field -> requireText(field, "multi_match 查询字段不能为空")).toList();
    }
}
