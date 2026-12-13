package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.codec.Base64;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.HMac;
import cn.hutool.crypto.digest.HmacAlgorithm;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 飞书自定义群机器人通知插件
 */
@Slf4j
@Component
public class FeishuNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "飞书通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String webhook = MapUtil.getStr(params, "webhook", "").trim();
        String secret = MapUtil.getStr(params, "secret", "").trim();
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知");

        Assert.isTrue(StrUtil.isNotBlank(webhook), "飞书 Webhook 地址不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        String message = StrUtil.isNotBlank(title) ? title + "\n" + content : content;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("msg_type", "text");
        body.put("content", Map.of("text", message));

        // 若配置了飞书签名密钥，按官方规范计算 timestamp + "\n" + secret 的 HmacSHA256 签名
        if (StrUtil.isNotBlank(secret)) {
            long timestamp = System.currentTimeMillis() / 1000L;
            String stringToSign = timestamp + "\n" + secret;
            HMac hMac = new HMac(HmacAlgorithm.HmacSHA256, stringToSign.getBytes(StandardCharsets.UTF_8));
            String sign = Base64.encode(hMac.digest(new byte[0]));
            body.put("timestamp", String.valueOf(timestamp));
            body.put("sign", sign);
        }

        return HttpReq.post(webhook)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                    boolean success = Objects.nonNull(json)
                            && json.has("code")
                            && json.get("code").getAsInt() == 0;
                    if (!success) {
                        log.error("飞书通知返回失败: {}", res.body());
                    }
                    return success;
                });
    }
}
