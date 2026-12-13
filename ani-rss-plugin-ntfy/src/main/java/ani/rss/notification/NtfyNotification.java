package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ntfy 推送通知插件（采用 JSON 发布接口，天然支持中文标题与多标签）
 */
@Slf4j
@Component
public class NtfyNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "ntfy 通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String host = StrUtil.removeSuffix(StrUtil.blankToDefault(MapUtil.getStr(params, "host", ""), "https://ntfy.sh").trim(), "/");
        String topic = StrUtil.removePrefix(MapUtil.getStr(params, "topic", "").trim(), "/");
        String token = MapUtil.getStr(params, "token", "").trim();
        String username = MapUtil.getStr(params, "username", "").trim();
        String password = MapUtil.getStr(params, "password", "").trim();
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知").trim();
        Integer priority = MapUtil.getInt(params, "priority", 3);
        String tagsStr = MapUtil.getStr(params, "tags", "").trim();

        Assert.notBlank(host, "ntfy 服务地址不能为空");
        Assert.notBlank(topic, "ntfy Topic 不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("topic", topic);
        body.put("message", content);
        if (StrUtil.isNotBlank(title)) {
            body.put("title", title);
        }
        if (Objects.nonNull(priority) && priority >= 1 && priority <= 5) {
            body.put("priority", priority);
        }
        if (StrUtil.isNotBlank(tagsStr)) {
            List<String> tags = StrUtil.split(tagsStr.replace('，', ','), ',')
                    .stream()
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .toList();
            if (CollUtil.isNotEmpty(tags)) {
                body.put("tags", tags);
            }
        }

        // 使用根路径 JSON Body 发布，避免 HTTP Header 中非 ASCII 中文标题编码问题
        HttpRequest request = HttpReq.post(host).body(GsonStatic.toJson(body));
        if (StrUtil.isNotBlank(token)) {
            request.bearerAuth(token);
        } else if (StrUtil.isNotBlank(username) && StrUtil.isNotBlank(password)) {
            request.basicAuth(username, password);
        }

        return request.thenFunction(res -> {
            boolean ok = res.isOk();
            if (!ok) {
                log.error("ntfy 通知返回失败 status: {} body: {}", res.getStatus(), res.body());
            }
            return ok;
        });
    }
}
