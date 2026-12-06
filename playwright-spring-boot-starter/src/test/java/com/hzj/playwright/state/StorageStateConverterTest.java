package com.hzj.playwright.state;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hzj.playwright.core.state.StorageStateConverter;
import com.hzj.playwright.exception.PlaywrightStarterException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * cookie 导出 → storageState 的规范化测试：格式对齐、去重、丢弃残缺条目。
 */
class StorageStateConverterTest {

    @Test
    void shouldNormalizeExtensionExport() {
        String raw = """
                [
                  {"name":"cookie2","value":"abc","domain":".taobao.com","path":"/","secure":true,
                   "httpOnly":true,"sameSite":"no_restriction","expirationDate":1790000000.123,
                   "hostOnly":false,"session":false},
                  {"name":"t","value":"t-value","domain":".taobao.com","path":"/","httpOnly":true,
                   "sameSite":"lax","expires":1790000000000},
                  {"name":"tmp","value":"1","domain":".taobao.com","session":true},
                  {"name":"broken","value":"1"},
                  {"name":"cookie2","value":"newer","domain":".taobao.com","path":"/","secure":true}
                ]
                """;

        StorageStateConverter.Result result = StorageStateConverter.normalize(raw);

        assertThat(result.skipped()).isEqualTo(1);
        assertThat(result.cookies()).hasSize(3);
        assertThat(result.domains()).containsExactly(".taobao.com");
        assertThat(result.hasSessionCookie()).isTrue();

        Map<String, Object> cookie2 = result.cookies().get(0);
        assertThat(cookie2).containsEntry("name", "cookie2")
                .containsEntry("value", "newer")       // 同名去重保留最后一条
                .containsEntry("sameSite", "None")
                .containsEntry("secure", true)
                .containsEntry("httpOnly", true)
                .containsEntry("path", "/")
                .containsEntry("expires", 1_790_000_000L);

        Map<String, Object> session = result.cookies().get(2);
        assertThat(session).containsEntry("name", "tmp").containsEntry("expires", -1L);
    }

    @Test
    void shouldAcceptStorageStateObjectForm() {
        String raw = """
                {"cookies":[{"name":"cna","value":"x","domain":"taobao.com","path":"/"}],"origins":[]}
                """;

        StorageStateConverter.Result result = StorageStateConverter.normalize(raw);

        assertThat(result.cookies()).hasSize(1);
        assertThat(result.cookies().get(0)).containsEntry("domain", "taobao.com")
                .containsEntry("expires", -1L)
                .doesNotContainKey("sameSite");
    }

    @Test
    void shouldWritePlaywrightCompatibleJsonAndCreateParentDirs(@TempDir Path dir) throws Exception {
        Path source = dir.resolve("export.json");
        Path target = dir.resolve("state/storage-state.json");
        Files.writeString(source, """
                [{"name":"t","value":"v","domain":".taobao.com","httpOnly":true,
                  "sameSite":"unspecified","expirationDate":1800000000}]
                """);

        StorageStateConverter.Result result = StorageStateConverter.convert(source, target);

        assertThat(result.cookies()).hasSize(1);
        JsonNode root = new ObjectMapper().readTree(Files.readString(target));
        assertThat(root.path("cookies")).hasSize(1);
        assertThat(root.path("origins").isArray()).isTrue();
        JsonNode cookie = root.path("cookies").get(0);
        assertThat(cookie.path("sameSite").asText()).isEqualTo("Lax");
        assertThat(cookie.path("expires").asLong()).isEqualTo(1_800_000_000L);
        assertThat(cookie.path("httpOnly").asBoolean()).isTrue();
    }

    @Test
    void shouldRejectInvalidInput() {
        assertThatThrownBy(() -> StorageStateConverter.normalize("not json"))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("解析失败");
        assertThatThrownBy(() -> StorageStateConverter.normalize("{\"foo\":1}"))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("cookies");
        assertThatThrownBy(() -> StorageStateConverter.normalize(""))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("为空");
    }

    @Test
    void shouldRejectMissingSourceFile(@TempDir Path dir) {
        assertThatThrownBy(() -> StorageStateConverter.convert(
                dir.resolve("nope.json"), dir.resolve("out.json")))
                .isInstanceOf(PlaywrightStarterException.class)
                .hasMessageContaining("不存在");
    }

    @Test
    void shouldReportNoSessionCookieWhenOnlyAnonymousCookies() {
        String raw = """
                [{"name":"other","value":"v","domain":".taobao.com"}]
                """;
        List<Map<String, Object>> cookies = StorageStateConverter.normalize(raw).cookies();

        assertThat(cookies).hasSize(1);
        assertThat(StorageStateConverter.normalize(raw).hasSessionCookie()).isFalse();
    }
}
