package com.hzj.wechat.core.xcx;

import com.hzj.wechat.core.xcx.face.WechatXcxFaceCertHashUtils;
import com.hzj.wechat.core.xcx.face.domain.WechatXcxFaceCertInfo;
import com.hzj.wechat.core.xcx.face.domain.WechatXcxFaceQueryVerifyInfoResponse;
import com.hzj.wechat.core.xcx.face.enums.WechatXcxFaceCertType;
import com.hzj.wechat.core.xcx.face.enums.WechatXcxFaceVerifyResult;
import com.hzj.wechat.core.xcx.safety_control.domain.WechatXcxSafetyControlUserRiskRankRequest;
import com.hzj.wechat.core.xcx.safety_control.domain.WechatXcxSafetyControlUserRiskRankResponse;
import com.hzj.wechat.core.xcx.safety_control.enums.WechatXcxSafetyControlRiskRank;
import com.hzj.wechat.core.xcx.safety_control.enums.WechatXcxSafetyControlScene;
import com.hzj.wechat.core.xcx.sec_check.domain.WechatXcxSecCheckMediaRequest;
import com.hzj.wechat.core.xcx.sec_check.domain.WechatXcxSecCheckMsgRequest;
import com.hzj.wechat.core.xcx.sec_check.domain.WechatXcxSecCheckMsgResponse;
import com.hzj.wechat.core.xcx.sec_check.enums.WechatXcxSecCheckLabel;
import com.hzj.wechat.core.xcx.sec_check.enums.WechatXcxSecCheckMediaType;
import com.hzj.wechat.core.xcx.sec_check.enums.WechatXcxSecCheckScene;
import com.hzj.wechat.core.xcx.sec_check.enums.WechatXcxSecCheckSuggest;
import com.hzj.wechat.utils.WechatPayUtils;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 小程序安全类接口的序列化契约测试。
 *
 * <p>重点校验：微信接口中 scene/version/media_type/risk_rank/label/verify_ret 等字段在 JSON 里是
 * <b>数字</b>，Gson 默认会把枚举序列化成字符串，必须依靠 WechatIntegerEnumTypeAdapterFactory 纠正。</p>
 */
class WechatXcxSecurityApiContractTest {

    @Test
    void shouldSerializeSecCheckMsgRequestWithNumericSceneAndVersion() {
        WechatXcxSecCheckMsgRequest request = new WechatXcxSecCheckMsgRequest();
        request.content = "hello world!";
        request.openid = "OPENID";
        request.scene = WechatXcxSecCheckScene.PROFILE;

        String json = WechatPayUtils.toJson(request);

        assertThat(json).contains("\"scene\":1");
        assertThat(json).contains("\"version\":2");
        assertThat(json).doesNotContain("\"scene\":\"1\"");
        // requestHost / requestPath / requestMethod 不能进入请求体
        assertThat(json).doesNotContain("requestHost");
        assertThat(json).doesNotContain("requestPath");
        assertThat(json).doesNotContain("requestMethod");
    }

    @Test
    void shouldSerializeMediaRequestWithNumericMediaType() {
        WechatXcxSecCheckMediaRequest request = new WechatXcxSecCheckMediaRequest();
        request.mediaUrl = "https://example.com/a.png";
        request.mediaType = WechatXcxSecCheckMediaType.IMAGE;
        request.openid = "OPENID";
        request.scene = WechatXcxSecCheckScene.COMMENT;

        String json = WechatPayUtils.toJson(request);

        assertThat(json).contains("\"media_type\":2");
        assertThat(json).contains("\"scene\":2");
        assertThat(json).doesNotContain("\"media_type\":\"2\"");
    }

    @Test
    void shouldDeserializeMsgSecCheckResponse() {
        String json = "{\"errcode\":0,\"errmsg\":\"ok\",\"result\":{\"suggest\":\"risky\",\"label\":20001},"
                + "\"detail\":[{\"strategy\":\"content_model\",\"errcode\":0,\"suggest\":\"risky\","
                + "\"label\":20006,\"prob\":90}],\"trace_id\":\"60ae120f-371d5872-7941a05b\"}";

        WechatXcxSecCheckMsgResponse response = WechatPayUtils.fromJson(json, WechatXcxSecCheckMsgResponse.class);

        assertThat(response.errcode).isZero();
        assertThat(response.traceId).isEqualTo("60ae120f-371d5872-7941a05b");
        assertThat(response.result.suggest).isEqualTo(WechatXcxSecCheckSuggest.RISKY);
        assertThat(response.result.label).isEqualTo(WechatXcxSecCheckLabel.POLITICS);
        assertThat(response.detail).hasSize(1);
        assertThat(response.detail.get(0).label).isEqualTo(WechatXcxSecCheckLabel.ILLEGAL);
        assertThat(response.detail.get(0).prob).isEqualTo(90);
        assertThat(response.result.suggest.isRisky()).isTrue();
    }

    @Test
    void shouldSerializeRiskRankRequestWithNumericScene() {
        WechatXcxSafetyControlUserRiskRankRequest request = new WechatXcxSafetyControlUserRiskRankRequest();
        request.appid = "wx1234567890";
        request.openid = "OPENID";
        request.scene = WechatXcxSafetyControlScene.UGC;
        request.clientIp = "127.0.0.1";
        request.isTest = false;

        String json = WechatPayUtils.toJson(request);

        assertThat(json).contains("\"scene\":2");
        assertThat(json).contains("\"is_test\":false");
        assertThat(json).doesNotContain("\"scene\":\"2\"");
    }

    @Test
    void shouldDeserializeRiskRankResponse() {
        String json = "{\"errcode\":0,\"errmsg\":\"getuserriskrank succ\",\"risk_rank\":3,\"unoin_id\":123456}";

        WechatXcxSafetyControlUserRiskRankResponse response =
                WechatPayUtils.fromJson(json, WechatXcxSafetyControlUserRiskRankResponse.class);

        assertThat(response.riskRank).isEqualTo(WechatXcxSafetyControlRiskRank.RANK_3);
        assertThat(response.unoinId).isEqualTo(123456L);
    }

    @Test
    void shouldDeserializeQueryVerifyInfoResponse() {
        String json = "{\"errcode\":0,\"errmsg\":\"\",\"verify_ret\":10000}";

        WechatXcxFaceQueryVerifyInfoResponse response =
                WechatPayUtils.fromJson(json, WechatXcxFaceQueryVerifyInfoResponse.class);

        assertThat(response.verifyRet).isEqualTo(WechatXcxFaceVerifyResult.SUCCESS);
        assertThat(response.verifyRet.isSuccess()).isTrue();
    }

    @Test
    void shouldBuildCertHashMatchingOfficialSample() {
        WechatXcxFaceCertInfo certInfo = new WechatXcxFaceCertInfo();
        certInfo.certType = WechatXcxFaceCertType.IDENTITY_CARD;
        certInfo.certName = "张三";
        certInfo.certNo = "310101199801011234";

        String certHash = WechatXcxFaceCertHashUtils.build(certInfo);

        assertThat(certHash).isEqualTo("3c241f7ff324977aeb91f173bb2a7b06569e6fd784d5573db34a636d8671108b");
    }
}
