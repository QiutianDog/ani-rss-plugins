package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 企业微信群机器人通知插件
 */
@Slf4j
@Component
public class WecomNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "企业微信通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String webhook = MapUtil.getStr(params, "webhook", "").trim();
        String msgType = StrUtil.blankToDefault(MapUtil.getStr(params, "msgType", ""), "text").trim();
        String title = MapUtil.getStr(params, "title", "").trim();

        Assert.notBlank(webhook, "企业微信 Webhook 地址不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        boolean isMarkdown = "markdown".equalsIgnoreCase(msgType);
        String message = StrUtil.isNotBlank(title)
                ? (isMarkdown ? "### " + title + "\n" + content : title + "\n" + content)
                : content;

        Map<String, Object> body = new LinkedHashMap<>();
        if (isMarkdown) {
            body.put("msgtype", "markdown");
            body.put("markdown", Map.of("content", message));
        } else {
            body.put("msgtype", "text");
            body.put("text", Map.of("content", message));
        }

        return HttpReq.post(webhook)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                    boolean success = Objects.nonNull(json)
                            && json.has("errcode")
                            && json.get("errcode").getAsInt() == 0;
                    if (!success) {
                        log.error("企业微信通知返回失败: {}", res.body());
                    }
                    return success;
                });
    }
}
