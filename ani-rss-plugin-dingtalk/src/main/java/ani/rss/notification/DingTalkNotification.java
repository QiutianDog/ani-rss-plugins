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
import cn.hutool.core.util.URLUtil;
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
 * 钉钉自定义群机器人通知插件
 */
@Slf4j
@Component
public class DingTalkNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "钉钉通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String webhook = MapUtil.getStr(params, "webhook", "").trim();
        String secret = MapUtil.getStr(params, "secret", "").trim();
        String msgType = StrUtil.blankToDefault(MapUtil.getStr(params, "msgType", ""), "text").trim();
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知").trim();

        Assert.notBlank(webhook, "钉钉 Webhook 地址不能为空");

        String url = webhook;
        // 若配置了加签密钥，按钉钉官方规范计算 timestamp + "\n" + secret 的 HmacSHA256 签名并拼接到查询参数
        if (StrUtil.isNotBlank(secret)) {
            long timestamp = System.currentTimeMillis();
            String stringToSign = timestamp + "\n" + secret;
            HMac hMac = new HMac(HmacAlgorithm.HmacSHA256, secret.getBytes(StandardCharsets.UTF_8));
            String sign = URLUtil.encodeAll(Base64.encode(hMac.digest(stringToSign.getBytes(StandardCharsets.UTF_8))));
            String joiner = url.contains("?") ? "&" : "?";
            url = url + joiner + "timestamp=" + timestamp + "&sign=" + sign;
        }

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        Map<String, Object> body = new LinkedHashMap<>();
        if ("markdown".equalsIgnoreCase(msgType)) {
            body.put("msgtype", "markdown");
            body.put("markdown", Map.of(
                    "title", title,
                    "text", "### " + title + "\n" + content
            ));
        } else {
            String message = StrUtil.isNotBlank(title) ? title + "\n" + content : content;
            body.put("msgtype", "text");
            body.put("text", Map.of("content", message));
        }

        return HttpReq.post(url)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                    boolean success = Objects.nonNull(json)
                            && json.has("errcode")
                            && json.get("errcode").getAsInt() == 0;
                    if (!success) {
                        log.error("钉钉通知返回失败: {}", res.body());
                    }
                    return success;
                });
    }
}
