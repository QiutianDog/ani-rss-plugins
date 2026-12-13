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
 * PushPlus（推送加）通知插件
 */
@Slf4j
@Component
public class PushPlusNotification implements BaseNotification {

    private static final String API_URL = "https://www.pushplus.plus/send";

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "PushPlus 通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String token = MapUtil.getStr(params, "token", "").trim();
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知").trim();
        String template = StrUtil.blankToDefault(MapUtil.getStr(params, "template", ""), "txt").trim();
        String channel = StrUtil.blankToDefault(MapUtil.getStr(params, "channel", ""), "wechat").trim();
        String topic = MapUtil.getStr(params, "topic", "").trim();

        Assert.notBlank(token, "PushPlus Token 不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", token);
        body.put("title", title);
        body.put("content", content);
        body.put("template", template);
        body.put("channel", channel);
        if (StrUtil.isNotBlank(topic)) {
            body.put("topic", topic);
        }

        return HttpReq.post(API_URL)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                    boolean success = Objects.nonNull(json)
                            && json.has("code")
                            && json.get("code").getAsInt() == 200;
                    if (!success) {
                        log.error("PushPlus 通知返回失败: {}", res.body());
                    }
                    return success;
                });
    }
}
