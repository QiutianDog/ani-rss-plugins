package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Gotify 自托管推送通知插件
 */
@Slf4j
@Component
public class GotifyNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "Gotify 通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String host = StrUtil.removeSuffix(MapUtil.getStr(params, "host", "").trim(), "/");
        String token = MapUtil.getStr(params, "token", "").trim();
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知").trim();
        Integer priority = MapUtil.getInt(params, "priority", 5);

        Assert.notBlank(host, "Gotify 地址不能为空");
        Assert.notBlank(token, "Gotify App Token 不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("message", content);
        if (Objects.nonNull(priority) && priority >= 0) {
            body.put("priority", priority);
        }

        return HttpReq.post(host + "/message")
                .header("X-Gotify-Key", token)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    boolean ok = res.isOk();
                    if (!ok) {
                        log.error("Gotify 通知返回失败 status: {} body: {}", res.getStatus(), res.body());
                    }
                    return ok;
                });
    }
}
